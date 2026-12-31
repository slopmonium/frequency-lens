package net.blumonium.frequencylens.compat.gtceu.multiblock;

import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;

/** Tells, tick by tick, whether a machine works. */
final class WorkClock {
    private final RecipeLogic logic;
    private RecipeLogic.Status status;
    private int progress;
    private int duration;
    private long runningTime;
    private boolean works;
    private boolean begins;

    WorkClock(RecipeLogic logic) {
        this.logic = logic;
        remember();
    }

    /** Called at the end of every tick. */
    void tick() {
        boolean wasActive = status == RecipeLogic.Status.WORKING || status == RecipeLogic.Status.WAITING;
        // GregTech counts the ticks a machine works in a row, but starts over when it finishes and goes idle.
        boolean finished = wasActive && logic.isIdle() && progress + 1 >= duration;
        works = finished || logic.getTotalContinuousRunningTime() > runningTime;
        begins = (logic.isWorking() || logic.isWaiting()) && logic.getProgress() == 0 && (works || !wasActive);
        remember();
    }

    private void remember() {
        status = logic.getStatus();
        progress = logic.getProgress();
        duration = logic.getDuration();
        runningTime = logic.getTotalContinuousRunningTime();
    }

    /** Whether a recipe made progress in this tick. */
    boolean works() {
        return works;
    }

    /** Whether it is stuck partway through a recipe. */
    boolean waits() {
        return !works && status == RecipeLogic.Status.WAITING;
    }

    /** Whether it took the ingredients for another run in this tick. */
    boolean begins() {
        return begins;
    }
}
