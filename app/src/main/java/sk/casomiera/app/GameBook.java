package sk.casomiera.app;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Persistent game ledger. Points and statistics are derived from events, not duplicate counters. */
public final class GameBook {
    public static final int TURN=0, TIMEOUT=1, VIOLATION=2, LEGACY_POINTS=3, LEGACY_TIME=4, MANUAL_POINTS=5;
    public static final int MAX_POINTS=9999;
    public static final class Event {
        public final int kind, player;
        public final long value, at;
        public final boolean reversible;
        public Event(int kind,int player,long value,long at,boolean reversible){
            if(kind<TURN||kind>MANUAL_POINTS||player<0||value<0)throw new IllegalArgumentException();
            this.kind=kind;this.player=player;this.value=value;this.at=at;this.reversible=reversible;
        }
    }
    public static final class Round {
        public final int number;
        public final long started;
        public long finished;
        public final int[] rack;
        public int winner=-1; // -1 when no clear winner, otherwise roster index
        public boolean completed,legacy;
        public final ArrayList<Event> events=new ArrayList<>();
        public Round(int number,int players,long started){
            if(players<2||players>20||number<1)throw new IllegalArgumentException();
            this.number=number;this.started=started;this.rack=new int[players];
        }
        public void add(int kind,int player,long value,long at,boolean reversible){
            if(player<0||player>=rack.length)throw new IllegalArgumentException();
            events.add(new Event(kind,player,value,at,reversible));
        }
        public long sum(int kind,int player){
            long total=0;for(Event e:events)if(e.kind==kind&&e.player==player)total+=e.value;return total;
        }
        public int count(int kind,int player){
            int n=0;for(Event e:events)if(e.kind==kind&&e.player==player)n++;return n;
        }
        public long points(int player){
            return (completed?rack[player]:0)+sum(TIMEOUT,player)+sum(VIOLATION,player)+sum(LEGACY_POINTS,player)+sum(LEGACY_TIME,player)+sum(MANUAL_POINTS,player);
        }
        public long activeMs(){long total=0;for(Event e:events)if(e.kind==TURN)total+=e.value;return total;}
        public void complete(int[] values,int winner,long at){
            if(values.length!=rack.length||winner<-1||winner>=rack.length)throw new IllegalArgumentException();
            for(int v:values)if(v<0||v>MAX_POINTS)throw new IllegalArgumentException();
            System.arraycopy(values,0,rack,0,rack.length);
            this.winner=winner;this.completed=true;this.finished=at;
        }
        public Event reversibleTurn(int current){
            if(completed||events.isEmpty())return null;
            Event e=events.get(events.size()-1);
            return e.kind==TURN&&e.reversible&&(e.player+1)%rack.length==current?e:null;
        }
        public Event undoTurn(int current){
            Event e=reversibleTurn(current);if(e!=null)events.remove(events.size()-1);return e;
        }
        public boolean removePenalty(Event e){return (e.kind==TIMEOUT||e.kind==VIOLATION||e.kind==MANUAL_POINTS)&&events.remove(e);}
    }
    public static final class Game {
        public final long id, started;
        public final String[] names;
        public final ArrayList<Round> rounds=new ArrayList<>();
        public long archivedAt;
        public Game(long id,long started,String[] names){
            if(names.length<2||names.length>20)throw new IllegalArgumentException();
            this.id=id;this.started=started;this.names=names.clone();
        }
        public Round addRound(int number,long now){Round r=new Round(number,names.length,now);rounds.add(r);return r;}
        public Round current(){return rounds.get(rounds.size()-1);}
        public long points(int player){long total=0;for(Round r:rounds)total+=r.points(player);return total;}
        public long sum(int kind,int player){long total=0;for(Round r:rounds)total+=r.sum(kind,player);return total;}
        public int rank(int i){int result=1;long p=points(i);for(int j=0;j<names.length;j++)if(points(j)<p)result++;return result;}
        public long minimum(){long min=Long.MAX_VALUE;for(int i=0;i<names.length;i++)min=Math.min(min,points(i));return min;}
        public int wins(int player){int n=0;for(Round r:rounds)if(r.completed&&!r.legacy&&r.winner==player)n++;return n;}
        public boolean hasActivity(){for(Round r:rounds)if(r.completed||!r.events.isEmpty())return true;return false;}
    }
    public static final class Stats {
        public final String name;
        public int games,rounds,wins,turns,timeouts,violations;
        public long activeMs, fastestMs=Long.MAX_VALUE, completedMs, points, timeoutPoints, violationPoints;
        Stats(String name){this.name=name;}
        public double averageTurnMs(){return turns==0?0:(double)activeMs/turns;}
        public double averageRoundMs(){return rounds==0?0:(double)completedMs/rounds;}
    }
    public final ArrayList<Game> games=new ArrayList<>();
    public Game active;
    public Game start(String[] names,long now){
        if(active!=null)throw new IllegalStateException("Active game");
        long id=now;for(Game g:games)id=Math.max(id,g.id+1);
        active=new Game(id,now,names);active.addRound(1,now);games.add(active);return active;
    }
    public void archive(long now){
        if(active==null)return;
        if(!active.hasActivity())games.remove(active);else active.archivedAt=now;
        active=null;
    }
    public ArrayList<Stats> stats(Game only){
        Map<String,Stats> result=new LinkedHashMap<>();
        for(Game g:games){
            if(only!=null&&only!=g)continue;
            for(int i=0;i<g.names.length;i++){
                String key=g.names[i].trim().toLowerCase(Locale.ROOT);
                Stats s=result.get(key);if(s==null){s=new Stats(g.names[i]);result.put(key,s);}
                s.games++;s.points+=g.points(i);
                for(Round r:g.rounds){
                    if(r.completed&&!r.legacy){s.rounds++;if(r.winner==i)s.wins++;s.completedMs+=r.sum(TURN,i);}
                    for(Event e:r.events)if(e.player==i){
                        if(e.kind==TURN){s.turns++;s.activeMs+=e.value;s.fastestMs=Math.min(s.fastestMs,e.value);}
                        else if(e.kind==TIMEOUT){s.timeouts++;s.timeoutPoints+=e.value;}
                        else if(e.kind==VIOLATION){s.violations++;s.violationPoints+=e.value;}
                        else if(e.kind==LEGACY_TIME)s.timeoutPoints+=e.value;
                    }
                }
            }
        }
        return new ArrayList<>(result.values());
    }
    public static int inferredWinner(int[] values){
        int winner=-1;
        for(int i=0;i<values.length;i++)if(values[i]==0){if(winner!=-1)return -1;winner=i;}
        return winner;
    }
    /** Expiry freezes the clock and records exactly one turn and one penalty. */
    public static boolean expire(Round r,TurnClock c,long now,long wall,int penalty){
        if(!c.expired(now))return false;
        int player=c.current();
        r.add(TURN,player,c.durationMs(),wall,false);
        r.add(TIMEOUT,player,penalty,wall,false);
        c.pause(now);return true;
    }
    public static boolean manualTurn(Round r,TurnClock c,long now,long wall){
        if(!c.running()||c.expired(now))return false;
        r.add(TURN,c.current(),c.durationMs()-c.millis(now),wall,true);
        c.next(now);return true;
    }
    public static boolean continueExpired(TurnClock c,long now){
        if(c.running()||c.millis(now)!=0)return false;
        c.next(now);c.resume(now);return true;
    }
}
