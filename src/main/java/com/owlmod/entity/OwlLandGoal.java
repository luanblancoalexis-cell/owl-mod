package com.owlmod.entity;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Cuando amanece y el buho esta volando, busca un sitio (suelo o copa de arbol) y aterriza. */
public class OwlLandGoal extends Goal {
    private final OwlEntity owl;
    private Vec3 target;

    public OwlLandGoal(OwlEntity owl) {
        this.owl = owl;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (!owl.level().isDay() || owl.isOwlSleeping() || owl.onGround()) return false;
        if (owl.getLastHurtByMob() != null) return false;
        if (owl.getRandom().nextInt(10) != 0) return false;
        this.target = findPerch();
        return this.target != null;
    }

    @Override
    public boolean canContinueToUse() {
        return owl.level().isDay() && !owl.getNavigation().isDone();
    }

    @Override
    public void start() {
        owl.getNavigation().moveTo(target.x, target.y, target.z, 1.0);
    }

    @Override
    public void stop() {
        owl.getNavigation().stop();
    }

    private Vec3 findPerch() {
        Level level = owl.level();
        for (int i = 0; i < 10; i++) {
            int x = owl.getBlockX() + owl.getRandom().nextInt(17) - 8;
            int z = owl.getBlockZ() + owl.getRandom().nextInt(17) - 8;
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(x, owl.getBlockY(), z));
            if (level.getBlockState(top.below()).blocksMotion()
                    && level.getBlockState(top).isAir()
                    && level.getFluidState(top).isEmpty()) {
                return Vec3.atBottomCenterOf(top);
            }
        }
        return null;
    }
}
