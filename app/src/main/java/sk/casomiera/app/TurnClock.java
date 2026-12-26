package sk.casomiera.app;

/** Deterministic game clock; callers supply monotonic elapsed milliseconds. */
public final class TurnClock {
    private final int players;
    private final long durationMs;
    private long deadline, remaining;
    private int index;
    private boolean running;
    public TurnClock(int players, int seconds, long now) {
        if (players < 2 || seconds < 10 || seconds > 600) throw new IllegalArgumentException();
        this.players = players;
        durationMs = seconds * 1000L;
        remaining = durationMs;
        resume(now);
    }
    public static TurnClock restorePaused(int players,int seconds,int index,long remaining,long now) {
        TurnClock c=new TurnClock(players,seconds,now);
        if(index<0||index>=players||remaining<0||remaining>c.durationMs)throw new IllegalArgumentException();
        c.index=index;c.remaining=remaining;c.running=false;
        return c;
    }
    public long durationMs() { return durationMs; }
    public int current() { return index; }
    public int nextIndex() { return (index + 1) % players; }
    public boolean running() { return running; }
    public long millis(long now) { return running ? Math.max(0, deadline - now) : remaining; }
    public int seconds(long now) { return (int)((millis(now) + 999)/1000); }
    public boolean expired(long now) { return running && millis(now) == 0; }
    public void next(long now) {
        index = nextIndex();
        remaining = durationMs;
        if (running) deadline = now + durationMs;
    }
    public void pause(long now) {
        if (!running) return;
        remaining = millis(now);
        running = false;
    }
    public void resume(long now) {
        if (running) return;
        deadline = now + remaining;
        running = true;
    }
}
