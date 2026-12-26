package sk.casomiera.app;
public class ScoreBoardTest {
    private static void eq(long a,long b){if(a!=b)throw new AssertionError(a+" != "+b);}
    private static void yes(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args) {
        ScoreBoard s=new ScoreBoard(3);
        eq(s.total(0),0);eq(s.total(1),0);eq(s.rank(2),1);
        TurnClock c=new TurnClock(3,60,0);
        // Manual turn: no penalty.
        yes(!s.finishTurn(c,30000));eq(s.total(0),0);
        // Timeout belongs to the player before switching turns.
        yes(c.expired(90000));yes(s.finishTurn(c,90000));
        eq(s.total(1),5);eq(s.total(2),0);eq(s.timeoutPoints(1),5);eq(c.current(),2);
        yes(!s.finishTurn(c,90001));eq(s.total(1),5);eq(s.total(2),0);
        s.addRemaining(new int[]{10,0,8});
        eq(s.total(0),10);eq(s.total(1),5);eq(s.total(2),8);eq(s.minimum(),5);eq(s.rank(1),1);
        s.timeout(2);yes(s.undoRemaining());eq(s.total(2),5);eq(s.total(0),0);eq(s.total(1),5);
        s.addRemaining(new int[]{5,0,0});eq(s.rank(0),1);eq(s.rank(1),1);eq(s.rank(2),1);
        try{s.addRemaining(new int[]{1,-1,0});throw new AssertionError();}catch(IllegalArgumentException expected){}
        eq(s.total(0),5);eq(s.total(1),5);
        ScoreBoard restored=new ScoreBoard(3);
        for(int i=0;i<3;i++)restored.restore(i,s.total(i),s.timeoutPoints(i));
        restored.restoreLast(new long[]{5,0,0});yes(restored.undoRemaining());eq(restored.total(0),0);
        TurnClock p=TurnClock.restorePaused(3,60,2,17000,200000);
        eq(p.current(),2);eq(p.seconds(999999),17);yes(!p.running());p.resume(300000);yes(p.expired(317000));
        System.out.println("ScoreBoard: všetky testy prešli.");
    }
}
