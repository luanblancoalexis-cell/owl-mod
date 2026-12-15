package com.owlmod.entity;

import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;

/** De dia, si esta posado en el suelo y nadie esta cerca, el buho duerme. */
public class OwlSleepGoal extends Goal {
    private final OwlEntity owl;

    public OwlSleepGoal(OwlEntity owl) {
        this.owl = owl;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP, Flag.LOOK));
    }

    private boolean shouldSleep() {
        return owl.level().isDay()
                && owl.onGround()
                && !owl.isInWaterOrBubble()
                && owl.getLastHurtByMob() == null
                && owl.getTarget() == null
                && owl.level().getNearestPlayer(owl, 3.0) == null;
    }

    @Override
    public boolean canUse() {
        return shouldSleep();
    }

    @Override
    public boolean canContinueToUse() {
        return shouldSleep();
    }

    @Override
    public void start() {
        owl.getNavigation().stop();
        owl.setOwlSleeping(true);
    }

    @Override
    public void tick() {
        owl.getNavigation().stop();
    }

    @Override
    public void stop() {
        owl.setOwlSleeping(false);
    }
}
