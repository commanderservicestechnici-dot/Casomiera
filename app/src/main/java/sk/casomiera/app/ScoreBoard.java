package sk.casomiera.app;

import java.util.Arrays;

/** Lower scores are better. All scores are attached to player indices, not names. */
public final class ScoreBoard {
    public static final int TIMEOUT_POINTS = 5;
    public static final int MAX_ENTRY = 9999;
    private final long[] totals, timeoutPoints;
    private long[] lastAddition;
    public ScoreBoard(int players) {
        if (players < 2 || players > 20) throw new IllegalArgumentException();
        totals = new long[players]; timeoutPoints = new long[players];
    }
    public int size() { return totals.length; }
    public long total(int i) { return totals[i]; }
    public long timeoutPoints(int i) { return timeoutPoints[i]; }
    public long lastAddition(int i) { return lastAddition == null ? 0 : lastAddition[i]; }
    public boolean canUndo() { return lastAddition != null; }
    public void restore(int i, long total, long timeout) {
        if (timeout < 0 || total < timeout || timeout % TIMEOUT_POINTS != 0) throw new IllegalArgumentException();
        totals[i] = total; timeoutPoints[i] = timeout;
    }
    public void restoreLast(long[] values) {
        if (values.length != size()) throw new IllegalArgumentException();
        for (int i=0;i<size();i++) if (values[i]<0 || values[i]>MAX_ENTRY || values[i]>totals[i]-timeoutPoints[i]) throw new IllegalArgumentException();
        lastAddition = values.clone();
    }
    public void timeout(int i) {
        long total=Math.addExact(totals[i],TIMEOUT_POINTS);
        long penalty=Math.addExact(timeoutPoints[i],TIMEOUT_POINTS);
        totals[i]=total; timeoutPoints[i]=penalty;
    }
    /** Complete the turn atomically, recording the expired player's penalty before switching. */
    public boolean finishTurn(TurnClock clock,long now) {
        if(!clock.running())throw new IllegalStateException("Clock paused");
        boolean timedOut=clock.expired(now);
        if(timedOut)timeout(clock.current());
        clock.next(now);
        return timedOut;
    }
    public void addRemaining(int[] values) {
        if(values.length != size()) throw new IllegalArgumentException();
        long[] next=totals.clone(), addition=new long[size()];
        for (int i=0;i<size();i++) {
            if(values[i]<0 || values[i]>MAX_ENTRY) throw new IllegalArgumentException();
            next[i]=Math.addExact(next[i],values[i]); addition[i]=values[i];
        }
        System.arraycopy(next,0,totals,0,size());
        lastAddition=addition;
    }
    public boolean undoRemaining() {
        if(lastAddition==null)return false;
        for(int i=0;i<size();i++)totals[i]-=lastAddition[i];
        lastAddition=null;
        return true;
    }
    public void clearUndo(){lastAddition=null;}
    public long minimum(){return Arrays.stream(totals).min().getAsLong();}
    public int rank(int i){int rank=1;for(long total:totals)if(total<totals[i])rank++;return rank;}
}
