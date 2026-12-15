package com.owlmod.entity;

import java.util.EnumSet;
import java.util.List;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Caza nocturna: detecta una presa -> se queda quieto observandola (FOCUS) -> se lanza en
 * picado (DIVE) -> la agarra y la sube (CARRY) -> la aprieta flotando en el aire (SQUEEZE)
 * -> la mata sin soltarla (RELEASE) y solo entonces la suelta.
 */
public class OwlHuntGoal extends Goal {
    private enum Phase { FOCUS, DIVE, CARRY, SQUEEZE, RELEASE }

    // ---- ajustes (ticks: 20 = 1 segundo) ----
    private static final double SCAN_RANGE_H = 24.0;
    private static final double SCAN_RANGE_V = 14.0;
    private static final int SCAN_INTERVAL = 4;        // cada cuantas evaluaciones busca presas
    private static final int FOCUS_MIN_TICKS = 30;     // concentracion: 1.5s ...
    private static final int FOCUS_EXTRA_TICKS = 30;   // ... hasta 3s
    private static final int LOST_SIGHT_LIMIT = 40;    // aguanta 2s sin verla antes de rendirse
    private static final int DIVE_TIMEOUT = 140;
    private static final double DIVE_SPEED = 2.0;
    private static final double CARRY_SPEED = 1.3;
    private static final double CARRY_HEIGHT = 14.0;   // cuantos bloques sube a la presa
    private static final int CARRY_TIMEOUT = 240;      // si no logra subir, sigue igual a los 12s
    private static final int SQUEEZE_TICKS = 30;       // 1.5s apretandola en el aire antes de matarla
    private static final int RELEASE_TICKS = 25;       // sostiene el cadaver durante su animacion de muerte
    private static final int MAX_REGRABS = 40;         // reintentos de agarre si la presa se escurre
    private static final int COOLDOWN_MIN = 400;       // espera entre cazas (20s ...
    private static final int COOLDOWN_EXTRA = 400;     // ... hasta 40s)
    private static final int ABORT_COOLDOWN = 100;

    private final OwlEntity owl;
    private LivingEntity prey;
    private Phase phase;
    private boolean finished;
    private int timer;
    private int lostSight;
    private int regrabs;
    private int scanDelay;

    // CARRY
    private double riseTargetY;
    private double lastY;
    private int stuckTicks;
    private int sidestepTicks;
    private Vec3 sideDir = Vec3.ZERO;

    private long nextHuntTick = 0L;

    public OwlHuntGoal(OwlEntity owl) {
        this.owl = owl;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean canUse() {
        Level level = owl.level();
        if (level.isDay() || owl.isOwlSleeping() || owl.getGrudge() != null) return false;
        if (owl.isVehicle() || owl.isPassenger()) return false;
        if (level.getGameTime() < nextHuntTick) return false;
        if (--scanDelay > 0) return false;
        scanDelay = SCAN_INTERVAL;

        List<LivingEntity> list = level.getEntitiesOfClass(LivingEntity.class,
                owl.getBoundingBox().inflate(SCAN_RANGE_H, SCAN_RANGE_V, SCAN_RANGE_H),
                e -> owl.isPrey(e) && canSee(e));
        if (list.isEmpty()) return false;

        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity e : list) {
            double d = owl.distanceToSqr(e);
            if (d < bestDist) {
                bestDist = d;
                best = e;
            }
        }
        this.prey = best;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (finished || prey == null) return false;
        return prey.isAlive() || phase == Phase.RELEASE;
    }

    @Override
    public void start() {
        finished = false;
        phase = Phase.FOCUS;
        timer = FOCUS_MIN_TICKS + owl.getRandom().nextInt(FOCUS_EXTRA_TICKS);
        lostSight = 0;
        regrabs = 0;
        owl.getNavigation().stop();
    }

    @Override
    public void stop() {
        // si sigue agarrada (interrumpido), la suelta
        if (prey != null && prey.getVehicle() == owl) {
            prey.stopRiding();
        }
        prey = null;
        phase = null;
        owl.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (prey == null || phase == null) return;
        switch (phase) {
            case FOCUS -> tickFocus();
            case DIVE -> tickDive();
            case CARRY -> tickCarry();
            case SQUEEZE -> tickSqueeze();
            case RELEASE -> tickRelease();
        }
    }

    // ---------- vision ----------

    /** Ve a la presa si hay linea de vision hacia su cabeza, su centro o sus pies. */
    private boolean canSee(LivingEntity e) {
        Vec3 from = owl.getEyePosition();
        Vec3[] points = {
                e.getEyePosition(),
                e.position().add(0.0, e.getBbHeight() * 0.5, 0.0),
                e.position().add(0.0, 0.1, 0.0)
        };
        for (Vec3 p : points) {
            HitResult hit = owl.level().clip(new ClipContext(from, p,
                    ClipContext.Block.COLLIDE, ClipContext.Fluid.NONE, owl));
            if (hit.getType() == HitResult.Type.MISS) return true;
        }
        return false;
    }

    // ---------- agarre ----------

    /** Mantiene a la presa sujeta: si se escurre, la vuelve a agarrar. false = la perdio. */
    private boolean keepGrip() {
        if (prey.getVehicle() != owl) {
            if (!prey.isAlive() || ++regrabs > MAX_REGRABS
                    || owl.distanceToSqr(prey) > 16.0 || !prey.startRiding(owl, true)) {
                return false;
            }
        }
        prey.setDeltaMovement(Vec3.ZERO);
        prey.fallDistance = 0.0F;
        return true;
    }

    private void hover() {
        owl.getNavigation().stop();
        owl.getMoveControl().setWantedPosition(owl.getX(), owl.getY(), owl.getZ(), 1.0);
    }

    // ---------- fases ----------

    private void tickFocus() {
        if (!stillValidPrey()) { abort(); return; }
        owl.getLookControl().setLookAt(prey, 40.0F, 40.0F);
        hover();

        if (canSee(prey)) lostSight = 0;
        else if (++lostSight > LOST_SIGHT_LIMIT) { abort(); return; }

        if (--timer <= 0) {
            phase = Phase.DIVE;
            timer = DIVE_TIMEOUT;
            owl.playSound(SoundEvents.PHANTOM_SWOOP, 1.0F, 1.3F);
        }
    }

    private void tickDive() {
        if (!stillValidPrey() || --timer <= 0) { abort(); return; }
        owl.getMoveControl().setWantedPosition(prey.getX(), prey.getY() + 0.2, prey.getZ(), DIVE_SPEED);
        owl.getLookControl().setLookAt(prey, 60.0F, 60.0F);

        boolean touching = owl.getBoundingBox().inflate(0.6).intersects(prey.getBoundingBox())
                || owl.position().distanceToSqr(prey.position()) < 2.25;
        if (touching) grab();
    }

    private void grab() {
        if (prey.startRiding(owl, true)) {
            phase = Phase.CARRY;
            timer = CARRY_TIMEOUT;
            riseTargetY = owl.getY() + CARRY_HEIGHT;
            lastY = owl.getY();
            stuckTicks = 0;
            sidestepTicks = 0;
            regrabs = 0;
            owl.playSound(SoundEvents.PHANTOM_BITE, 1.0F, 1.2F);
        } else {
            abort();
        }
    }

    private void tickCarry() {
        if (!keepGrip()) { abort(); return; }

        double y = owl.getY();
        if (y >= riseTargetY || --timer <= 0) {
            phase = Phase.SQUEEZE;
            timer = SQUEEZE_TICKS;
            return;
        }

        // Sube. Si se queda atascado (copa de arbol encima), se desplaza de lado un momento.
        if (sidestepTicks > 0) {
            sidestepTicks--;
        } else if (y - lastY < 0.03) {
            if (++stuckTicks > 10) {
                double a = owl.getRandom().nextDouble() * Math.PI * 2.0;
                sideDir = new Vec3(Math.cos(a), 0.0, Math.sin(a));
                sidestepTicks = 15;
                stuckTicks = 0;
            }
        } else {
            stuckTicks = 0;
        }
        lastY = y;

        Vec3 target = sidestepTicks > 0
                ? owl.position().add(sideDir.scale(3.0)).add(0.0, 1.0, 0.0)
                : owl.position().add(0.0, 4.0, 0.0);
        owl.getMoveControl().setWantedPosition(target.x, target.y, target.z, CARRY_SPEED);
    }

    /** Flota en lo alto apretando a la presa, y despues la mata sin soltarla. */
    private void tickSqueeze() {
        if (!keepGrip()) { abort(); return; }
        hover();
        if (--timer <= 0) {
            prey.hurt(owl.damageSources().mobAttack(owl), 1000.0F);
            owl.playSound(SoundEvents.PHANTOM_BITE, 1.0F, 0.8F);
            owl.heal(1.0F);
            phase = Phase.RELEASE;
            timer = RELEASE_TICKS;
        }
    }

    /** Sigue sosteniendo el cadaver mientras dura su animacion de muerte. */
    private void tickRelease() {
        hover();
        if (prey.getVehicle() == owl) {
            prey.setDeltaMovement(Vec3.ZERO);
            prey.fallDistance = 0.0F;
        }
        if (--timer <= 0 || prey.isRemoved() || prey.getVehicle() != owl) {
            finish();
        }
    }

    private void finish() {
        finished = true;
        nextHuntTick = owl.level().getGameTime() + COOLDOWN_MIN + owl.getRandom().nextInt(COOLDOWN_EXTRA);
    }

    private void abort() {
        finished = true;
        nextHuntTick = owl.level().getGameTime() + ABORT_COOLDOWN;
    }

    private boolean stillValidPrey() {
        return !owl.level().isDay()
                && owl.getGrudge() == null
                && owl.isPrey(prey)
                && owl.distanceToSqr(prey) < 36.0 * 36.0;
    }
}
