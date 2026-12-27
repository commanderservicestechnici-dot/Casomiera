package sk.casomiera.app;
public class GameBookTest {
    static void eq(long a,long b){if(a!=b)throw new AssertionError(a+" != "+b);}
    static void yes(boolean v){if(!v)throw new AssertionError();}
    public static void main(String[] args){
        GameBook b=new GameBook();GameBook.Game g=b.start(new String[]{"Tibor","Luca","Vacak"},1);
        GameBook.Round r=g.current();TurnClock c=new TurnClock(3,60,0);
        yes(GameBook.manualTurn(r,c,10000,11));eq(c.current(),1);
        eq(r.sum(GameBook.TURN,0),10000);yes(r.reversibleTurn(1)!=null);
        GameBook.Event und=r.undoTurn(1);eq(und.value,10000);eq(r.activeMs(),0);
        c=TurnClock.restorePaused(3,60,0,50000,10000);c.resume(10000);
        c.pause(15000);c.resume(25000);
        yes(GameBook.manualTurn(r,c,30000,22));eq(r.sum(GameBook.TURN,0),20000);
        r.add(GameBook.VIOLATION,1,15,23,false);eq(g.points(1),15);
        yes(GameBook.expire(r,c,90000,24,5));eq(c.current(),1);yes(!c.running());eq(c.millis(90000),0);
        yes(!GameBook.expire(r,c,100000,25,5));eq(g.points(1),20);eq(r.count(GameBook.TIMEOUT,1),1);
        yes(GameBook.continueExpired(c,100000));eq(c.current(),2);eq(c.seconds(100000),60);
        yes(!GameBook.continueExpired(c,100001));
        eq(GameBook.inferredWinner(new int[]{10,0,20}),1);eq(GameBook.inferredWinner(new int[]{0,0,1}),-1);
        r.complete(new int[]{10,0,20},1,30);
        eq(g.wins(1),1);eq(g.points(1),20);eq(g.points(0),10);eq(g.rank(0),1);
        GameBook.Round r2=g.addRound(2,31);r2.complete(new int[]{0,2,4},0,40);
        eq(g.wins(0),1);eq(g.points(1),22);
        GameBook.Stats s=b.stats(g).get(1);eq(s.rounds,2);eq(s.wins,1);eq(s.timeouts,1);eq(s.violations,1);eq(s.turns,1);eq(s.activeMs,60000);
        r.complete(new int[]{12,0,20},1,30);eq(g.points(0),12);
        yes(r.removePenalty(r.events.get(1)));eq(g.points(1),7);
        b.archive(45);b.start(new String[]{"Tibor","Luca"},50);eq(b.active.points(1),0);eq(b.stats(null).get(1).wins,1);eq(b.games.size(),2);
        System.out.println("GameBook: všetky testy prešli.");
    }
}
