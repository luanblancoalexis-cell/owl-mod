package com.owlmod.entity;

import java.util.EnumSet;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * Si le pegas al buho: se lanza contra ti (CHARGE), se sube encima tuyo y te picotea unos
 * segundos (PERCH) y despues huye (FLEE) dejandote danado. Si le pegas mientras esta
 * subido, se asusta y huye antes.
 */
public class OwlRetaliateGoal extends Goal {
    private enum Phase { CHARGE, PERCH, FLEE }

    // ---- ajustes (ticks: 20 = 1 segundo) ----
    private static final int CHARGE_TIMEOUT = 100;
    private static final double CHARGE_SPEED = 1.8;
    private static final int PERCH_TICKS = 80;          // 4s subido encima tuyo
    private static final int PECK_INTERVAL = 16;        // un picotazo cada 0.8s (daño = atributo ATTACK_DAMAGE)
    private static final float FINAL_RAKE_DAMAGE = 2.0F; // zarpazo final antes de huir
    private static final int FLEE_TICKS = 100;
    private static final double FLEE_SPEED = 2.0;
    private static final int COOLDOWN_AFTER = 600;      // 30s sin volver a atacar

    private final OwlEntity owl;
    private LivingEntity target;
    private Phase phase;
    private int timer;
    private float healthAtPerch;
    private Vec3 fleePos = Vec3.ZERO;

    public OwlRetaliateGoal(OwlEntity owl) {
        this.owl = owl;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public boolean canUse() {
        return validTarget(owl.getGrudge());
    }

    @Override
    public boolean canContinueToUse() {
        if (phase == Phase.FLEE) return timer > 0;
        return validTarget(target);
    }

    private boolean validTarget(LivingEntity t) {
        return t != null && t.isAlive() && !t.isSpectator() && t.level() == owl.level();
    }

    @Override
    public void start() {
        target = owl.getGrudge();
        phase = Phase.CHARGE;
        timer = CHARGE_TIMEOUT;
        owl.ejectPassengers();
        owl.getNavigation().stop();
        owl.playSound(SoundEvents.PHANTOM_SWOOP, 1.0F, 1.0F);
    }

    @Override
    public void stop() {
        if (owl.isPassenger()) owl.stopRiding();
        if (phase != Phase.FLEE) owl.clearGrudge(COOLDOWN_AFTER);
        phase = null;
        target = null;
    }

    @Override
    public void tick() {
        if (phase == null) return;
        switch (phase) {
            case CHARGE -> tickCharge();
            case PERCH -> tickPerch();
            case FLEE -> tickFlee();
        }
    }

    private void tickCharge() {
        if (--timer <= 0) { beginFlee(); return; }
        owl.getMoveControl().setWantedPosition(target.getX(),
                target.getY() + target.getBbHeight() * 0.8, target.getZ(), CHARGE_SPEED);
        owl.getLookControl().setLookAt(target, 60.0F, 60.0F);

        boolean touching = owl.getBoundingBox().inflate(0.3).intersects(target.getBoundingBox());
        if (touching) {
            owl.startRiding(target, true); // si falla, se queda revoloteando y picoteando
            phase = Phase.PERCH;
            timer = PERCH_TICKS;
            healthAtPerch = owl.getHealth();
            owl.playSound(SoundEvents.PARROT_HURT, 1.0F, 0.8F);
        }
    }

    private void tickPerch() {
        // le pegaste: se asusta y huye
        if (owl.getHealth() < healthAtPerch) { beginFlee(); return; }

        boolean riding = owl.getVehicle() == target;
        owl.getLookControl().setLookAt(target, 30.0F, 30.0F);
        if (riding) {
            owl.getNavigation().stop();
            owl.setYRot(target.getYRot());
            owl.yBodyRot = target.getYRot();
            owl.yHeadRot = target.getYRot();
        } else {
            // no pudo subirse: revolotea pegado a la cabeza
            owl.getMoveControl().setWantedPosition(target.getX(),
                    target.getY() + target.getBbHeight() * 0.9, target.getZ(), CHARGE_SPEED);
        }

        if (timer % PECK_INTERVAL == 0 && owl.distanceToSqr(target) < 4.0) {
            owl.doHurtTarget(target);
        }

        if (--timer <= 0) {
            if (owl.distanceToSqr(target) < 6.25) {
                target.hurt(owl.damageSources().mobAttack(owl), FINAL_RAKE_DAMAGE);
            }
            beginFlee();
        }
    }

    private void beginFlee() {
        if (owl.isPassenger()) owl.stopRiding();
        Vec3 away = new Vec3(owl.getX() - target.getX(), 0.0, owl.getZ() - target.getZ());
        if (away.lengthSqr() < 1.0E-4) {
            double a = owl.getRandom().nextDouble() * Math.PI * 2.0;
            away = new Vec3(Math.cos(a), 0.0, Math.sin(a));
        }
        away = away.normalize();
        fleePos = owl.position().add(away.x * 28.0, 12.0, away.z * 28.0);
        phase = Phase.FLEE;
        timer = FLEE_TICKS;
        owl.clearGrudge(COOLDOWN_AFTER);
    }

    private void tickFlee() {
        timer--;
        owl.getMoveControl().setWantedPosition(fleePos.x, fleePos.y, fleePos.z, FLEE_SPEED);
        if (owl.position().distanceToSqr(fleePos) < 4.0) timer = 0;
    }
}
