package sk.casomiera.app;
public class TurnClockTest {
    private static void eq(long a, long b) { if (a != b) throw new AssertionError(a+" != "+b); }
    private static void yes(boolean condition) { if (!condition) throw new AssertionError(); }
    public static void main(String[] args) {
        TurnClock c = new TurnClock(3,60,1000);
        eq(c.current(),0); eq(c.seconds(1000),60); eq(c.seconds(1001),60);
        eq(c.seconds(56000),5); eq(c.seconds(60000),1); yes(!c.expired(60999));
        yes(c.expired(61000)); eq(c.seconds(61000),0);
        c.next(61000); eq(c.current(),1); eq(c.seconds(61000),60);
        c.next(91000); eq(c.current(),2); eq(c.seconds(91000),60);
        c.pause(101000); eq(c.seconds(999999),50); yes(!c.expired(999999));
        c.resume(200000); eq(c.seconds(200000),50); yes(c.expired(250000));
        c.next(250000); eq(c.current(),0); eq(c.seconds(250000),60);
        c.pause(251000); c.next(260000); eq(c.current(),1); eq(c.seconds(300000),60);
        c.resume(300000); eq(c.seconds(300000),60);
        TurnClock quick = new TurnClock(2,10,0); eq(quick.seconds(5000),5); yes(quick.expired(10000));
        System.out.println("TurnClock: všetky testy prešli.");
    }
}
