package com.owlmod.entity;

import java.util.EnumSet;
import java.util.List;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Caza nocturna: detecta una presa -> se queda quieto observandola (FOCUS) -> se lanza en
 * picado (DIVE) -> la agarra con las patas, la sube en el aire (CARRY) y la mata arriba.
 */
public class OwlHuntGoal extends Goal {
    private enum Phase { FOCUS, DIVE, CARRY }

    // ---- ajustes (ticks: 20 = 1 segundo) ----
    private static final double SCAN_RANGE_H = 18.0;
    private static final double SCAN_RANGE_V = 10.0;
    private static final int FOCUS_MIN_TICKS = 30;     // concentracion: 1.5s ...
    private static final int FOCUS_EXTRA_TICKS = 30;   // ... hasta 3s
    private static final int DIVE_TIMEOUT = 120;       // si no la alcanza en 6s, se rinde
    private static final double DIVE_SPEED = 2.0;      // multiplicador de vuelo en picado
    private static final double CARRY_SPEED = 1.3;
    private static final double CARRY_HEIGHT = 14.0;   // cuantos bloques sube a la presa
    private static final int CARRY_TIMEOUT = 200;      // si no logra subir, la mata igual a los 10s
    private static final int COOLDOWN_MIN = 400;       // espera entre cazas (20s ...
    private static final int COOLDOWN_EXTRA = 400;     // ... hasta 40s)
    private static final int ABORT_COOLDOWN = 100;

    private final OwlEntity owl;
    private LivingEntity prey;
    private Phase phase;
    private boolean finished;
    private int timer;
    private int lostSight;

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
        if (owl.getRandom().nextInt(10) != 0) return false;

        List<LivingEntity> list = level.getEntitiesOfClass(LivingEntity.class,
                owl.getBoundingBox().inflate(SCAN_RANGE_H, SCAN_RANGE_V, SCAN_RANGE_H),
                e -> owl.isPrey(e) && owl.hasLineOfSight(e));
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
        return !finished && prey != null && prey.isAlive();
    }

    @Override
    public void start() {
        finished = false;
        phase = Phase.FOCUS;
        timer = FOCUS_MIN_TICKS + owl.getRandom().nextInt(FOCUS_EXTRA_TICKS);
        lostSight = 0;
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
        }
    }

    // ---------- fases ----------

    private void tickFocus() {
        if (!stillValidPrey()) { abort(); return; }
        owl.getNavigation().stop();
        owl.getLookControl().setLookAt(prey, 40.0F, 40.0F);
        // se mantiene en su sitio (si esta en el aire, flota)
        owl.getMoveControl().setWantedPosition(owl.getX(), owl.getY(), owl.getZ(), 1.0);

        if (owl.hasLineOfSight(prey)) lostSight = 0;
        else if (++lostSight > 20) { abort(); return; }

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

        boolean touching = owl.getBoundingBox().inflate(0.25).intersects(prey.getBoundingBox())
                || owl.position().distanceToSqr(prey.position()) < 1.0;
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
            owl.playSound(SoundEvents.PHANTOM_BITE, 1.0F, 1.2F);
        } else {
            abort();
        }
    }

    private void tickCarry() {
        if (prey.getVehicle() != owl) { abort(); return; } // se solto o se la quitaron

        double y = owl.getY();
        if (y >= riseTargetY || --timer <= 0) {
            kill();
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

    private void kill() {
        if (prey.isAlive()) {
            prey.hurt(owl.damageSources().mobAttack(owl), 1000.0F);
        }
        prey.stopRiding(); // el cadaver (y su botin) caen desde arriba
        owl.playSound(SoundEvents.PHANTOM_BITE, 1.0F, 0.8F);
        owl.heal(1.0F);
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
                && owl.distanceToSqr(prey) < 30.0 * 30.0;
    }
}
