package com.assessment.engine.model;

/**
 * Execution priority levels for tasks. Lower numeric rank executes first.
 */
public enum TaskPriority {
    CRITICAL(1),
    HIGH(2),
    NORMAL(3),
    LOW(4);

    private final int rank;

    TaskPriority(int rank) {
        this.rank = rank;
    }

    public int getRank() {
        return rank;
    }
}
