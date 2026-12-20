package ru.dtpsaa.sinusac.collector;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;

/**
 * Cheap target-relative aim context: the angular error from the player's look
 * direction to the centre of the nearby player they are aiming at best.
 * Main thread only (uses Bukkit entity state).
 */
public final class AimExtras {

    private static final double RANGE = 6.0D;

    public static final class Aim {
        public final float ey;
        public final float ep;
        public final float d;

        public final int tid;
        Aim(float ey, float ep, float d, int tid) {
            this.tid = tid;
            this.ey = ey;
            this.ep = ep;
            this.d = d;
        }
    }

    private AimExtras() {
    }

    public static Aim nearest(Player player, float yaw, float pitch) {
        if (player.getWorld().getPlayerCount() < 2)
            return null;
        Location eye = player.getEyeLocation();
        double ex = eye.getX(), ey = eye.getY(), ez = eye.getZ();
        Aim best = null;
        double bestScore = Double.MAX_VALUE;
        for (Player target : player.getWorld().getNearbyPlayers(eye, RANGE)) {
            if (target == player || target.getGameMode() == GameMode.SPECTATOR || !player.canSee(target))
                continue;
            BoundingBox box = target.getBoundingBox();
            double cx = (box.getMinX() + box.getMaxX()) * 0.5D;
            double cy = (box.getMinY() + box.getMaxY()) * 0.5D;
            double cz = (box.getMinZ() + box.getMaxZ()) * 0.5D;
            double dx = cx - ex, dy = cy - ey, dz = cz - ez;
            double horizontal = Math.sqrt(dx * dx + dz * dz);
            float targetYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            float targetPitch = (float) -Math.toDegrees(Math.atan2(dy, horizontal));
            float errYaw = wrap(targetYaw - yaw);
            float errPitch = targetPitch - pitch;
            double score = (double) errYaw * errYaw + (double) errPitch * errPitch;
            if (score >= bestScore)
                continue;
            double qx = clamp(ex, box.getMinX(), box.getMaxX()) - ex;
            double qy = clamp(ey, box.getMinY(), box.getMaxY()) - ey;
            double qz = clamp(ez, box.getMinZ(), box.getMaxZ()) - ez;
            bestScore = score;
            best = new Aim(round(errYaw), round(errPitch), round((float) Math.sqrt(qx * qx + qy * qy + qz * qz)), target.getEntityId());
        }
        return best;
    }

    private static float wrap(float degrees) {
        float v = degrees % 360.0F;
        if (v >= 180.0F)
            v -= 360.0F;
        else if (v < -180.0F)
            v += 360.0F;
        return v;
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    private static float round(float v) {
        return Math.round(v * 1000.0F) / 1000.0F;
    }
}
