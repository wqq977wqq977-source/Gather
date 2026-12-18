package com.qianwang.privatewealth;

/** Owned by one JobService invocation. Never complete or start new work for a stopped job. */
final class BackgroundRun {
    interface Completion { void finish(boolean success); }
    private volatile boolean stopped;
    boolean active() { return !stopped; }
    void stop() { stopped = true; }
}
