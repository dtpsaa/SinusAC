package ru.dtpsaa.sinusac.model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

public class PlayerSession {

    public final UUID uuid;
    public final String name;

    private final Deque<Frame> frames = new ArrayDeque<>();
    public final String streamId = UUID.randomUUID().toString();
    private long sequence;
    private long acknowledgedEnd;
    private long acknowledgedAt;
    private static final int NORMAL_TAIL = 60;
    private static final int RECOVERY_TAIL = 120;
    private static final long STREAM_TIMEOUT_NS = 10_000_000_000L;
    public long fightStart;
    public long lastStrikeNanos;
    public long lastAlertNanos;
    public String studyState = "insufficient";
    public void markHit(int target) {
        long now = System.nanoTime();
        if (lastStrikeNanos == 0 || now - lastStrikeNanos > STREAM_TIMEOUT_NS) {
            acknowledgedEnd = 0;
            fightStart = Math.max(1, sequence);
            studyState = "insufficient";
            lastAlertNanos = 0;
        }
        lastStrikeNanos = now;
        if (!frames.isEmpty()) frames.getLast().strike = target;
    }
    public int fightFrames() {
        return fightStart <= 0 ? 0 : (int)Math.min(frames.size(), sequence - fightStart + 1);
    }
    public long sequence() { return sequence; }

    // Keep the normal tail for compatibility. If more rotations have arrived
    // since the acknowledged request, send the missing suffix in the same call.
    public List<Frame> combatFrames(long now) {
        if (acknowledgedEnd == 0 || now - acknowledgedAt > STREAM_TIMEOUT_NS)
            return tail(NORMAL_TAIL);
        long fresh = sequence - acknowledgedEnd;
        return tail((int) Math.min(RECOVERY_TAIL, Math.max(NORMAL_TAIL, fresh)));
    }

    public void acknowledgeCombat(long end, long sentAt) {
        if (end <= acknowledgedEnd || end > sequence) return;
        acknowledgedEnd = end;
        acknowledgedAt = sentAt;
    }

    public List<Frame> tail(int limit) {
        Deque<Frame> recent = new ArrayDeque<>();
        Iterator<Frame> it = frames.descendingIterator();
        while (it.hasNext() && recent.size() < limit) recent.addFirst(it.next());
        return new ArrayList<>(recent);
    }
    private final int maxFrames;

    private float prevYaw = Float.NaN;
    private float prevPitch = Float.NaN;

    private final Deque<Double> gcdYawHistory;
    private final Deque<Double> gcdPitchHistory;
    private final int gcdHistorySize;

    private double gcdYaw = 0.0D;
    private double gcdPitch = 0.0D;

    private int vl = 0;
    private int combatTicks = 0;


    public PlayerSession(UUID uuid, String name, int maxFrames, int gcdHistorySize) {
        this.uuid = uuid;
        this.name = name;
        this.maxFrames = maxFrames;
        this.gcdHistorySize = gcdHistorySize;
        this.gcdYawHistory = new ArrayDeque<>(gcdHistorySize);
        this.gcdPitchHistory = new ArrayDeque<>(gcdHistorySize);
    }

    public void addMovement(float yaw, float pitch) {
        addMovement(yaw, pitch, true);
    }

    public boolean addMovement(float yaw, float pitch, boolean enforceLimit) {
        return addMovement(yaw, pitch, enforceLimit, -1, null);
    }

    /**
     * Same frame stream as before (one frame per rotation change); {@code tick >= 0}
     * additionally attaches the extra context fields to the frame.
     */
    public boolean addMovement(float yaw, float pitch, boolean enforceLimit, int tick,
                               ru.dtpsaa.sinusac.collector.AimExtras.Aim aim) {
        if (Float.isNaN(this.prevYaw)) {
            this.prevYaw = yaw;
            this.prevPitch = pitch;
            return false;
        }
        updateGcd((yaw - this.prevYaw), (pitch - this.prevPitch));
        if (tick < 0) {
            this.frames.add(new Frame(yaw, pitch));
        } else {
            this.frames.add(new Frame(yaw, pitch, tick,
                    aim == null ? null : aim.ey, aim == null ? null : aim.ep, aim == null ? null : aim.d,
                    this.swings > 0 ? this.swings : null, this.attacks > 0 ? this.attacks : null, aim == null ? null : aim.tid));
            this.swings = 0;
            this.attacks = 0;
        }
        sequence++;
        while (enforceLimit && this.frames.size() > this.maxFrames)
            this.frames.removeFirst();
        this.prevYaw = yaw;
        this.prevPitch = pitch;
        return true;
    }

    private void updateGcd(double deltaYaw, double deltaPitch) {
        double absYaw = Math.abs(deltaYaw);
        double absPitch = Math.abs(deltaPitch);
        if (absYaw > 0.001D) {
            if (this.gcdYawHistory.size() >= this.gcdHistorySize)
                this.gcdYawHistory.pollFirst();
            this.gcdYawHistory.addLast(absYaw);
        }
        if (absPitch > 0.001D) {
            if (this.gcdPitchHistory.size() >= this.gcdHistorySize)
                this.gcdPitchHistory.pollFirst();
            this.gcdPitchHistory.addLast(absPitch);
        }
        if (this.gcdYawHistory.size() >= 5)
            this.gcdYaw = computeGcd(this.gcdYawHistory);
        if (this.gcdPitchHistory.size() >= 5)
            this.gcdPitch = computeGcd(this.gcdPitchHistory);
    }

    private double computeGcd(Deque<Double> history) {
        double result = 0.0D;
        for (Iterator<Double> iterator = history.iterator(); iterator.hasNext(); ) {
            double v = iterator.next();
            result = gcd(result, v);
            if (result < 1.0E-4D)
                return 0.0D;
        }
        return result;
    }

    private double gcd(double a, double b) {
        return (b < 1.0E-4D) ? a : gcd(b, a % b);
    }

    private int swings = 0;
    private int attacks = 0;

    public void noteSwing()         { this.swings = Math.min(this.swings + 1, 20); }
    public void noteAttack()        { this.attacks = Math.min(this.attacks + 1, 20); }

    public void tickCombat()        { this.combatTicks++; }
    public void resetCombatTicks()  { this.combatTicks = 0; }
    public int getCombatTicks()     { return this.combatTicks; }

    public List<Frame> getFrames()  { return new ArrayList<>(this.frames); }
    public int getFrameCount()      { return this.frames.size(); }

    public int addVl()              { return ++this.vl; }
    public void setVl(int vl)       { this.vl = Math.max(0, vl); }
    public int getVl()              { return this.vl; }

}
