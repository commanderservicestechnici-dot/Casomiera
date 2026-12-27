package sk.casomiera.app;

import org.json.JSONArray;
import org.json.JSONObject;

/** JSON serialization of the complete game history. */
public final class GameStore {
    private GameStore(){}
    public static String encode(GameBook book) throws Exception {
        JSONObject root=new JSONObject();JSONArray games=new JSONArray();
        for(GameBook.Game g:book.games){
            JSONObject o=new JSONObject();o.put("id",g.id);o.put("started",g.started);o.put("archived",g.archivedAt);
            JSONArray names=new JSONArray();for(String n:g.names)names.put(n);o.put("names",names);
            JSONArray rounds=new JSONArray();
            for(GameBook.Round r:g.rounds){
                JSONObject q=new JSONObject();q.put("n",r.number);q.put("started",r.started);q.put("finished",r.finished);
                q.put("legacy",r.legacy);q.put("completed",r.completed);q.put("winner",r.winner);
                JSONArray rack=new JSONArray();for(int p:r.rack)rack.put(p);q.put("rack",rack);
                JSONArray events=new JSONArray();
                for(GameBook.Event e:r.events){JSONArray v=new JSONArray();v.put(e.kind);v.put(e.player);v.put(e.value);v.put(e.at);v.put(e.reversible);events.put(v);}
                q.put("events",events);rounds.put(q);
            }
            o.put("rounds",rounds);games.put(o);
        }
        root.put("games",games);root.put("active",book.active==null?-1:book.active.id);return root.toString();
    }
    public static GameBook decode(String json) throws Exception {
        GameBook b=new GameBook();JSONObject root=new JSONObject(json);JSONArray games=root.getJSONArray("games");
        long active=root.optLong("active",-1);
        for(int i=0;i<games.length();i++){
            JSONObject o=games.getJSONObject(i);JSONArray n=o.getJSONArray("names");String[] names=new String[n.length()];
            for(int j=0;j<n.length();j++)names[j]=n.getString(j);
            GameBook.Game g=new GameBook.Game(o.getLong("id"),o.getLong("started"),names);g.archivedAt=o.optLong("archived",0);
            JSONArray rounds=o.getJSONArray("rounds");
            for(int j=0;j<rounds.length();j++){
                JSONObject q=rounds.getJSONObject(j);GameBook.Round r=g.addRound(q.getInt("n"),q.getLong("started"));
                JSONArray events=q.getJSONArray("events");
                for(int k=0;k<events.length();k++){JSONArray e=events.getJSONArray(k);r.add(e.getInt(0),e.getInt(1),e.getLong(2),e.getLong(3),e.optBoolean(4,false));}
                r.legacy=q.optBoolean("legacy",false);if(q.getBoolean("completed")){
                    JSONArray rack=q.getJSONArray("rack");int[] values=new int[names.length];
                    for(int k=0;k<values.length;k++)values[k]=rack.getInt(k);
                    r.complete(values,q.getInt("winner"),q.getLong("finished"));
                }
            }
            if(g.rounds.isEmpty())throw new IllegalArgumentException("Empty game");
            b.games.add(g);if(g.id==active)b.active=g;
        }
        return b;
    }
}
