package com.owlmod.entity;

import com.owlmod.OwlMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomFlyingGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.FlyingAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;

public class OwlEntity extends PathfinderMob implements FlyingAnimal {

    private static final EntityDataAccessor<Boolean> DATA_SLEEPING =
            SynchedEntityData.defineId(OwlEntity.class, EntityDataSerializers.BOOLEAN);

    // Duracion (en ticks) de las animaciones "especiales" (2.1667s y 2.625s)
    private static final int PREEN_TICKS = 44;
    private static final int HOP_TICKS = 53;

    // Estados de animacion (solo se actualizan en el cliente)
    public final AnimationState idleState = new AnimationState();
    public final AnimationState flyState = new AnimationState();
    public final AnimationState sleepState = new AnimationState();
    public final AnimationState preenState = new AnimationState();   // "anotheranimation"
    public final AnimationState hopState = new AnimationState();     // "otheranimation"
    private int actionTicks = 0;
    private int airTicks = 0;

    /** Presas del buho: ver data/owlmod/tags/entity_type/owl_prey.json (ademas, cualquier animal bebe). */
    public static final TagKey<EntityType<?>> PREY_TAG =
            TagKey.create(Registries.ENTITY_TYPE, OwlMod.id("owl_prey"));

    // Rencor: jugador que le pego al buho (solo servidor)
    private Player grudge;
    private long grudgeCooldownEnd = 0L;

    // Presa sujeta entre las patas (solo servidor). La sujecion es "a prueba de todo":
    // se re-monta y se fuerza su posicion en cada tick, sin importar lo que le pase al buho.
    private static final int HOLD_MAX_TICKS = 600;   // si ningun goal la mata, la mata a los 30s
    private static final int DEAD_HOLD_TICKS = 25;   // sostiene el cadaver durante su animacion de muerte
    private LivingEntity heldPrey;
    private int heldTicks = 0;
    private int heldDeadTicks = 0;

    public OwlEntity(EntityType<? extends OwlEntity> type, Level level) {
        super(type, level);
        this.moveControl = new FlyingMoveControl(this, 10, false);
        this.setPathfindingMalus(PathType.DANGER_FIRE, -1.0F);
        this.setPathfindingMalus(PathType.DAMAGE_FIRE, -1.0F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 10.0)
                .add(Attributes.FLYING_SPEED, 0.5)
                .add(Attributes.MOVEMENT_SPEED, 0.2)
                .add(Attributes.ATTACK_DAMAGE, 1.0);
    }

    /** Solo aparece de noche. */
    public static boolean checkOwlSpawnRules(EntityType<OwlEntity> type, ServerLevelAccessor level,
                                             MobSpawnType spawnType, BlockPos pos, RandomSource random) {
        long time = level.dayTime() % 24000L;
        boolean night = time >= 13000L && time < 23000L;
        return night && Mob.checkMobSpawnRules(type, level, spawnType, pos, random);
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        FlyingPathNavigation nav = new FlyingPathNavigation(this, level);
        nav.setCanOpenDoors(false);
        nav.setCanFloat(true);
        nav.setCanPassDoors(true);
        return nav;
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(1, new OwlRetaliateGoal(this));
        this.goalSelector.addGoal(2, new PanicGoal(this, 1.25));
        this.goalSelector.addGoal(3, new OwlHuntGoal(this));
        this.goalSelector.addGoal(4, new OwlSleepGoal(this));
        this.goalSelector.addGoal(5, new OwlLandGoal(this));
        this.goalSelector.addGoal(6, new WaterAvoidingRandomFlyingGoal(this, 1.0));
        this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8, 0.05F));
        this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 6.0F));
        this.goalSelector.addGoal(9, new RandomLookAroundGoal(this));
    }

    // ---------- presas y rencor ----------
    public boolean isPrey(LivingEntity e) {
        if (e == this || !e.isAlive() || e.isPassenger() || e.isVehicle()) return false;
        if (e instanceof Player || e instanceof OwlEntity) return false;
        if (e.hasCustomName()) return false;                          // mascotas con nametag: a salvo
        if (e instanceof TamableAnimal t && t.isTame()) return false; // mascotas domesticadas: a salvo
        if (e.getType().is(PREY_TAG)) return true;
        return e instanceof Animal && e.isBaby();                     // crias de cualquier animal
    }

    // ---------- presa sujeta ----------
    public LivingEntity getHeldPrey() {
        return this.heldPrey;
    }

    /** Agarra a la presa. Desde aqui no la suelta hasta que muere (o muere el buho). */
    public boolean holdPrey(LivingEntity prey) {
        prey.startRiding(this, true);
        this.heldPrey = prey;
        this.heldTicks = 0;
        this.heldDeadTicks = 0;
        return true;
    }

    /** Mata a la presa sin soltarla. Si no se deja matar, la suelta. */
    public void killHeldPrey() {
        if (this.heldPrey != null && this.heldPrey.isAlive()) {
            this.heldPrey.hurt(this.damageSources().mobAttack(this), 1000.0F);
            if (this.heldPrey.isAlive()) releasePrey();
        }
    }

    public void releasePrey() {
        if (this.heldPrey != null && this.heldPrey.getVehicle() == this) {
            this.heldPrey.stopRiding();
        }
        this.heldPrey = null;
    }

    private void tickHeldPrey() {
        LivingEntity prey = this.heldPrey;
        if (prey == null) return;
        if (prey.isRemoved()) { this.heldPrey = null; return; }

        if (prey.isAlive()) {
            if (++this.heldTicks >= HOLD_MAX_TICKS) {
                killHeldPrey();
                return;
            }
        } else if (++this.heldDeadTicks > DEAD_HOLD_TICKS) {
            releasePrey();
            return;
        }

        // Re-monta si algo la desmonto y, pase lo que pase, la clava a las patas.
        if (prey.getVehicle() != this) {
            prey.startRiding(this, true);
        }
        if (prey.getVehicle() != this) {
            prey.setPos(this.getX(), this.getY() - 0.35, this.getZ());
        }
        prey.setDeltaMovement(Vec3.ZERO);
        prey.fallDistance = 0.0F;
    }

    @Override
    public void die(DamageSource source) {
        releasePrey(); // si matan al buho, suelta a la presa
        super.die(source);
    }

    public Player getGrudge() {
        return this.grudge;
    }

    /** Termina el rencor y no vuelve a atacar a nadie durante cooldownTicks. */
    public void clearGrudge(int cooldownTicks) {
        this.grudge = null;
        this.grudgeCooldownEnd = this.level().getGameTime() + cooldownTicks;
    }

    // ---------- estado de sueno (sincronizado servidor -> cliente) ----------
    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_SLEEPING, false);
    }

    public boolean isOwlSleeping() {
        return this.entityData.get(DATA_SLEEPING);
    }

    public void setOwlSleeping(boolean sleeping) {
        this.entityData.set(DATA_SLEEPING, sleeping);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (!this.level().isClientSide && this.isOwlSleeping()) {
            this.setOwlSleeping(false);
        }
        boolean result = super.hurt(source, amount);
        if (result && !this.level().isClientSide && this.isAlive()) {
            if (source.getEntity() instanceof Player p && !p.isSpectator()
                    && this.grudge == null
                    && this.level().getGameTime() >= this.grudgeCooldownEnd) {
                this.grudge = p;
            }
        }
        return result;
    }

    // ---------- vuelo ----------
    @Override
    public boolean isFlying() {
        return !this.onGround();
    }

    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {
    }

    // ---------- animaciones (cliente) ----------
    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            this.setupAnimationStates();
        } else {
            this.tickHeldPrey();
        }
    }

    private void setupAnimationStates() {
        boolean asleep = this.isOwlSleeping();

        boolean onPlayer = this.isPassenger() && this.getVehicle() instanceof Player;
        if ((this.onGround() && !this.isPassenger()) || this.isInWater()) {
            this.airTicks = 0;
        } else {
            this.airTicks++;
        }
        // subido a un jugador: aletea mientras ataca
        boolean flying = (this.airTicks > 3 || onPlayer) && !asleep;
        boolean moving = !this.isPassenger() && this.walkAnimation.speed() > 0.02F;

        if (asleep) this.sleepState.startIfStopped(this.tickCount); else this.sleepState.stop();
        if (flying) this.flyState.startIfStopped(this.tickCount); else this.flyState.stop();

        if (asleep || flying || moving) {
            this.actionTicks = 0;
            this.preenState.stop();
            this.hopState.stop();
            this.idleState.stop();
            return;
        }

        // Posado y despierto: a veces se acicala o da un saltito
        if (this.actionTicks > 0) {
            this.actionTicks--;
            if (this.actionTicks == 0) {
                this.preenState.stop();
                this.hopState.stop();
            }
        } else if (this.random.nextInt(250) == 0) {
            if (this.random.nextBoolean()) {
                this.preenState.start(this.tickCount);
                this.actionTicks = PREEN_TICKS;
            } else {
                this.hopState.start(this.tickCount);
                this.actionTicks = HOP_TICKS;
            }
        }

        if (this.actionTicks == 0) this.idleState.startIfStopped(this.tickCount); else this.idleState.stop();
    }

    // ---------- sonidos (de loro, cambialos por los tuyos cuando tengas) ----------
    @Override
    protected SoundEvent getAmbientSound() {
        return this.isOwlSleeping() ? null : SoundEvents.PARROT_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.PARROT_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.PARROT_DEATH;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        this.playSound(SoundEvents.PARROT_STEP, 0.15F, 1.0F);
    }
}
