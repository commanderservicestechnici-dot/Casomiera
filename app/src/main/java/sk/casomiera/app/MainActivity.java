package sk.casomiera.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Vibrator;
import android.os.VibrationEffect;
import android.os.Build;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.text.DateFormat;
import java.util.Date;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    private static final int BG = 0xff101827, PANEL = 0xff1d2b3e, TEXT = 0xfff3f6ff;
    private static final int MUTED = 0xffb5c5dc, GREEN = 0xff43dfa8, YELLOW = 0xfffbd45e;
    private static final int ORANGE = 0xffffa55b, RED = 0xffff6678;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayList<Player> players = new ArrayList<>();
    private SharedPreferences prefs;
    private LinearLayout root, playerList;
    private EditText durationField, countdownField, warningField, timePenaltyField, violationField;
    private TextView activeName, nextName, clockState, voiceStatus, activeScore, penaltyNotice;
    private Button pauseButton, violationButton, undoTurnButton;
    private GameBook book=new GameBook();
    private boolean roundEnded, waiting, swiping, statsAll=true, restoringBackup;
    private int page=0;
    private String lastNotice="";
    private String[] scoreDraft;
    private float downX,downY;
    private ClockFace face;
    private Updater updater;
    private TextToSpeech tts;
    private ToneGenerator tone;
    private boolean ttsReady, destroyed, sound = true, hu;
    private int duration = 60, countdown=5, timeoutPenalty=5, violationPenalty=15, lastSeconds=-1, speechToken;
    private String warnings="";
    private final HashSet<Integer> warningSeconds=new HashSet<>();
    private int shownIndex=-1, shownColor=0;
    private boolean shownRunning;
    private long nextAllowed;
    private TurnClock clock;
    private String maleVoice = "", femaleVoice = "";
    private GameBook.Game game(){return book.active;}
    private GameBook.Round current(){return game().current();}
    private long wall(){return System.currentTimeMillis();}

    private static class Player {
        String name;
        int kind;
        Player(String n, int k) { name=n; kind=k; }
    }

    private String tr(String sk, String magyar) { return hu ? magyar : sk; }
    private int dp(float x) { return Math.round(x * getResources().getDisplayMetrics().density); }
    private long now() { return SystemClock.elapsedRealtime(); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("clock", MODE_PRIVATE);
        load();
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        try { tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 90); } catch (RuntimeException ignored) {}
        tts = new TextToSpeech(this, status -> handler.post(() -> {
            if (destroyed) return;
            ttsReady = status == TextToSpeech.SUCCESS;
            if (ttsReady) {
                try { tts.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()); }
                catch (RuntimeException ignored) {}
            }
            refreshVoiceStatus();
        }));
        if(game()!=null&&clock!=null)showScores();else showSetup();
        updater=new Updater(this,hu);updater.check(false);
    }

    private void load() {
        hu = prefs.getBoolean("hu", false);
        sound = prefs.getBoolean("sound", true);
        duration = Math.max(10, Math.min(600, prefs.getInt("duration",60)));
        countdown = Math.max(0, Math.min(duration,prefs.getInt("countdown",5)));
        timeoutPenalty=Math.max(0,Math.min(999,prefs.getInt("timeoutPenalty",5)));
        violationPenalty=Math.max(0,Math.min(999,prefs.getInt("violationPenalty",15)));
        warnings=prefs.getString("warnings","");
        parseWarnings(warnings,duration);
        maleVoice = prefs.getString("male_"+hu,"");
        femaleVoice = prefs.getString("female_"+hu,"");
        try {
            JSONArray a = new JSONArray(prefs.getString("players","[]"));
            for (int i=0; i<a.length() && i<20; i++) {
                JSONObject o=a.getJSONObject(i);
                players.add(new Player(o.optString("name"),Math.max(0,Math.min(3,o.optInt("kind")))));
            }
        } catch (Exception ignored) {}
        while (players.size()<2) players.add(new Player("",players.size()%2));
        String raw=prefs.getString("gameBook",null);
        try{
            if(raw!=null)book=GameStore.decode(raw);
            else if(prefs.getBoolean("session",false))migrateOldGame();
        }catch(Exception e){
            if(raw!=null)prefs.edit().putString("gameBook_recovery",raw).apply();
            book=new GameBook();
        }
        if(game()!=null)try{
            if(game().names.length!=players.size())throw new IllegalArgumentException();
            for(int i=0;i<players.size();i++)if(!game().names[i].equals(players.get(i).name))throw new IllegalArgumentException();
            roundEnded=current().completed||prefs.getBoolean("roundEnded",false);
            waiting=prefs.getBoolean("waiting",false);
            long remaining=Math.max(0,Math.min(duration*1000L,prefs.getLong("turnRemaining",duration*1000L)));
            // Legacy automatic clock did not preserve an expired waiting state.
            if(!waiting&&remaining==0&&!roundEnded)remaining=duration*1000L;
            clock=TurnClock.restorePaused(players.size(),duration,
                Math.max(0,Math.min(players.size()-1,prefs.getInt("turnIndex",0))),remaining,now());
            scoreDraft=new String[players.size()];Arrays.fill(scoreDraft,"");
            JSONArray draft=new JSONArray(prefs.getString("scoreDraft","[]"));
            for(int i=0;i<draft.length()&&i<scoreDraft.length;i++)scoreDraft[i]=draft.optString(i,"");
        }catch(Exception e){book.archive(wall());clock=null;}
    }
    private void migrateOldGame() throws Exception {
        JSONArray values=new JSONArray(prefs.getString("scores","[]"));
        if(values.length()!=players.size())return;
        GameBook.Game g=book.start(playerNames(),wall());
        int oldRound=Math.max(1,prefs.getInt("round",1));
        g.rounds.clear();
        GameBook.Round r=g.addRound(oldRound,wall());
        for(int i=0;i<values.length();i++){
            JSONObject o=values.getJSONObject(i);long total=Math.max(0,o.optLong("total",0));long timed=Math.max(0,Math.min(total,o.optLong("timeout",0)));
            if(total>timed)r.add(GameBook.LEGACY_POINTS,i,total-timed,wall(),false);
            if(timed>0)r.add(GameBook.LEGACY_TIME,i,timed,wall(),false);
        }
        // Older versions have no per-round winner or timing data. Retain the totals without inventing it.
        if(prefs.getBoolean("roundScored",false)){r.legacy=true;r.complete(new int[players.size()],-1,wall());}
    }
    private String[] playerNames(){String[] names=new String[players.size()];for(int i=0;i<names.length;i++)names[i]=players.get(i).name;return names;}
    private void save() {
        if(restoringBackup)return;
        JSONArray a=new JSONArray();
        try { for (Player p:players) { JSONObject o=new JSONObject();o.put("name",p.name);o.put("kind",p.kind);a.put(o); } }catch(Exception ignored){}
        SharedPreferences.Editor e=prefs.edit().putString("players",a.toString()).putBoolean("hu",hu).putBoolean("sound",sound)
            .putInt("duration",duration).putString("male_"+hu,maleVoice).putString("female_"+hu,femaleVoice)
            .putInt("countdown",countdown).putString("warnings",warnings).putInt("timeoutPenalty",timeoutPenalty)
            .putInt("violationPenalty",violationPenalty).putBoolean("session",game()!=null);
        try{e.putString("gameBook",GameStore.encode(book));}catch(Exception ex){return;}
        if(game()!=null&&clock!=null){
            JSONArray draft=new JSONArray();if(scoreDraft!=null)for(String d:scoreDraft)draft.put(d);
            e.putString("scoreDraft",draft.toString()).putBoolean("roundEnded",roundEnded).putBoolean("waiting",waiting)
                .putInt("turnIndex",clock.current()).putLong("turnRemaining",clock.millis(now()));
        }
        e.apply();
    }

    private GradientDrawable rounded(int fill, int radius) {
        GradientDrawable g = new GradientDrawable(); g.setColor(fill); g.setCornerRadius(dp(radius)); return g;
    }
    private TextView label(String value, int sp, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }
    private LinearLayout column() { LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout row() { LinearLayout l=new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private void gap(LinearLayout parent, int n) { View v=new View(this); parent.addView(v,new LinearLayout.LayoutParams(1,dp(n))); }
    private void marginAdd(LinearLayout parent,View child,int height,int top) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,height<0?height:dp(height)); p.topMargin=dp(top); parent.addView(child,p);
    }
    private Button button(String text,int bg,int color) {
        Button b=new Button(this); b.setAllCaps(false); b.setText(text); b.setTextSize(15); b.setTextColor(color);
        b.setTypeface(Typeface.DEFAULT,Typeface.BOLD); b.setBackground(rounded(bg,16)); b.setMinHeight(0); b.setMinimumHeight(0);
        b.setPadding(dp(9),0,dp(9),0); return b;
    }
    private EditText input(String value, String hint) {
        EditText e=new EditText(this); e.setText(value); e.setHint(hint); e.setTextColor(TEXT); e.setHintTextColor(MUTED);
        e.setTextSize(17); e.setSingleLine(true); e.setBackground(rounded(0xff293a50,12)); e.setPadding(dp(12),0,dp(10),0);
        return e;
    }
    private void watch(EditText e, java.util.function.Consumer<String> consumer) {
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){consumer.accept(s.toString());}
            public void afterTextChanged(Editable s){}
        });
    }
    private void newRoot() {
        root=column(); root.setPadding(dp(18),dp(14),dp(18),dp(14)); root.setBackgroundColor(BG);
        setContentView(root); getWindow().setStatusBarColor(BG); getWindow().setNavigationBarColor(BG);
    }
    private void hideKeyboard() {
        View focus=getCurrentFocus();
        if (focus!=null) {
            ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(focus.getWindowToken(),0);
            focus.clearFocus();
        }
    }

    private void showSetup() {
        page=0;clock=null;scoreDraft=null;roundEnded=false;waiting=false;lastNotice="";
        save();handler.removeCallbacks(tick);
        cancelSpeech();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        newRoot();
        LinearLayout header=row();
        TextView title=label(tr("Časomiera","Játékidő"),30,TEXT,true);
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        Button language=button(hu?"HU / SK":"SK / HU",PANEL,MUTED);
        header.addView(language,new LinearLayout.LayoutParams(dp(88),dp(42)));
        language.setOnClickListener(v->{
            readSettings(false);save();hu=!hu;if(updater!=null)updater.setHungarian(hu);
            maleVoice=prefs.getString("male_"+hu,""); femaleVoice=prefs.getString("female_"+hu,"");
            save(); showSetup();
        });
        root.addView(header);
        ScrollView scroll=new ScrollView(this); scroll.setFillViewport(false); scroll.setClipToPadding(false);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout content=column(); scroll.addView(content);
        gap(content,14);
        content.addView(label(tr("Hráči v poradí","Játékosok sorrendje"),20,TEXT,true));
        content.addView(label(tr("Zadaj mená a vyber typ hráča.","Add meg a neveket és a játékos típusát."),14,MUTED,false));
        playerList=column(); marginAdd(content,playerList,-2,10); rebuildPlayers();
        Button add=button(tr("+ Pridať hráča","+ Játékos hozzáadása"),PANEL,GREEN);
        marginAdd(content,add,48,8); add.setOnClickListener(v->{ if(players.size()<20){players.add(new Player("",0));rebuildPlayers();save();} });
        gap(content,20);
        content.addView(label(tr("Čas na jeden ťah","Egy kör ideje"),20,TEXT,true));
        LinearLayout settings=row();
        durationField=input(String.valueOf(duration),"60");
        durationField.setInputType(InputType.TYPE_CLASS_NUMBER);
        settings.addView(durationField,new LinearLayout.LayoutParams(0,dp(52),1));
        TextView sec=label(tr("  sekúnd","  másodperc"),16,MUTED,false);
        settings.addView(sec);
        marginAdd(content,settings,-2,8);
        content.addView(label(tr("10–600 sekúnd • predvolené 60","10–600 másodperc • alapérték 60"),13,MUTED,false));
        countdownField=settingField(content,tr("Hlasové odpočítavanie od (s)","Hangos visszaszámlálás ettől (mp)"),String.valueOf(countdown),true);
        content.addView(label(tr("0 = vypnuté. Napr. 10 znamená 10, 9 … 1.","0 = kikapcsolva. Pl. 10: 10, 9 … 1."),13,MUTED,false));
        warningField=settingField(content,tr("Oznámiť zostávajúci čas (s)","Hátralévő idő bemondása (mp)"),warnings,false);
        warningField.setHint("30, 15, 10");content.addView(label(tr("Voliteľné upozornenia oddelené čiarkou.","Opcionális, vesszővel elválasztott időpontok."),13,MUTED,false));
        timePenaltyField=settingField(content,tr("Trest za vypršaný čas","Időtúllépés büntetése"),String.valueOf(timeoutPenalty),true);
        violationField=settingField(content,tr("Trest za porušenie pravidiel","Szabálysértés büntetése"),String.valueOf(violationPenalty),true);
        gap(content,14);
        Switch sw=new Switch(this); sw.setText(tr("Hlas, alarm a odpočítavanie","Hang, riasztás és visszaszámlálás")); sw.setTextColor(TEXT); sw.setChecked(sound);
        sw.setOnCheckedChangeListener((b,on)->{sound=on;save();}); marginAdd(content,sw,48,0);
        Button speech=button(tr("Nastaviť a vyskúšať hlasy","Hangok beállítása és próbája"),PANEL,TEXT);
        marginAdd(content,speech,48,8); speech.setOnClickListener(v->voiceSettings());
        voiceStatus=label("",13,MUTED,false); marginAdd(content,voiceStatus,-2,8); refreshVoiceStatus();
        Button update=button(tr("Skontrolovať aktualizáciu","Frissítés keresése"),PANEL,TEXT);
        marginAdd(content,update,48,8);update.setOnClickListener(v->{if(updater!=null)updater.check(true);});
        LinearLayout archiveRow=row();
        Button history=button(tr("História hier","Játékelőzmények"),PANEL,GREEN);
        Button stats=button(tr("Štatistika","Statisztika"),PANEL,GREEN);
        archiveRow.addView(history,new LinearLayout.LayoutParams(0,dp(48),1));
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,dp(48),1);sp.leftMargin=dp(8);archiveRow.addView(stats,sp);
        history.setOnClickListener(v->{readSettings(false);save();showHistory();});stats.setOnClickListener(v->{readSettings(false);save();showStats();});
        marginAdd(content,archiveRow,-2,8);
        Button backup=button(tr("Záloha a obnova","Mentés és visszaállítás"),PANEL,TEXT);
        marginAdd(content,backup,46,8);backup.setOnClickListener(v->backupMenu());
        gap(content,12);
        Button start=button(tr("SPUSTIŤ HRU","JÁTÉK INDÍTÁSA"),GREEN,BG); start.setTextSize(19);
        marginAdd(root,start,60,10); start.setOnClickListener(v->startGame());
    }

    private String[] kinds() { return hu ? new String[]{"Férfi","Nő","Fiú","Lány"} : new String[]{"Muž","Žena","Chlapec","Dievča"}; }
    private void rebuildPlayers() {
        playerList.removeAllViews();
        for (int i=0;i<players.size();i++) {
            final int pos=i; Player p=players.get(i);
            LinearLayout panel=column(); panel.setPadding(dp(12),dp(10),dp(12),dp(10)); panel.setBackground(rounded(PANEL,18));
            LinearLayout top=row();
            TextView order=label((i+1)+".",18,GREEN,true); top.addView(order,new LinearLayout.LayoutParams(dp(32),-2));
            EditText name=input(p.name,tr("Meno hráča","Játékos neve"));
            name.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_WORDS);
            name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(35)});
            top.addView(name,new LinearLayout.LayoutParams(0,dp(48),1));
            watch(name,s->p.name=s); panel.addView(top);
            LinearLayout bottom=row();
            Spinner select=new Spinner(this,Spinner.MODE_DROPDOWN);
            ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,kinds());
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            select.setAdapter(adapter); select.setSelection(p.kind);
            select.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
                public void onNothingSelected(android.widget.AdapterView<?> a){}
                public void onItemSelected(android.widget.AdapterView<?> a,View v,int which,long id){p.kind=which;}
            });
            bottom.addView(select,new LinearLayout.LayoutParams(0,dp(44),1));
            Button up=button("↑",0xff293a50,TEXT),down=button("↓",0xff293a50,TEXT),remove=button("×",0xff293a50,RED);
            up.setContentDescription(tr("Posunúť vyššie","Mozgatás felfelé")); down.setContentDescription(tr("Posunúť nižšie","Mozgatás lefelé"));remove.setContentDescription(tr("Odstrániť hráča","Játékos törlése"));
            up.setEnabled(i>0); down.setEnabled(i<players.size()-1); remove.setEnabled(players.size()>2);
            for(Button b:new Button[]{up,down,remove}){LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(dp(42),dp(42));bp.leftMargin=dp(5);bottom.addView(b,bp);}
            up.setOnClickListener(v->{hideKeyboard();Collections.swap(players,pos,pos-1);rebuildPlayers();save();});
            down.setOnClickListener(v->{hideKeyboard();Collections.swap(players,pos,pos+1);rebuildPlayers();save();});
            remove.setOnClickListener(v->{hideKeyboard();players.remove(pos);rebuildPlayers();save();});
            marginAdd(panel,bottom,-2,5);marginAdd(playerList,panel,-2,8);
        }
    }

    private EditText settingField(LinearLayout content,String title,String value,boolean numeric){
        gap(content,12);content.addView(label(title,15,TEXT,true));
        EditText field=input(value,"");field.setInputType(numeric?InputType.TYPE_CLASS_NUMBER:InputType.TYPE_CLASS_TEXT);
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(numeric?3:80)});
        marginAdd(content,field,46,5);return field;
    }
    private int number(EditText v,int fallback,int min,int max,boolean validate){
        if(v==null)return fallback;
        try{int n=Integer.parseInt(v.getText().toString().trim());if(n<min||n>max)throw new NumberFormatException();return n;}
        catch(Exception e){if(validate)v.setError(min+"–"+max);return -1;}
    }
    private boolean parseWarnings(String value,int limit){
        HashSet<Integer> parsed=new HashSet<>();
        if(!value.trim().isEmpty())try{
            for(String part:value.trim().split("[,;\\s]+")){int n=Integer.parseInt(part);if(n<1||n>limit)throw new NumberFormatException();parsed.add(n);}
        }catch(Exception e){return false;}
        warningSeconds.clear();warningSeconds.addAll(parsed);return true;
    }
    private boolean readSettings(boolean validate){
        if(durationField==null)return true;
        int d=number(durationField,duration,10,600,validate);
        int c=number(countdownField,countdown,0,d<0?600:d,validate);
        int t=number(timePenaltyField,timeoutPenalty,0,999,validate),v=number(violationField,violationPenalty,0,999,validate);
        String w=warningField==null?warnings:warningField.getText().toString().trim();
        boolean wOk=parseWarnings(w,d<0?duration:d);
        if(!wOk&&validate&&warningField!=null)warningField.setError(tr("Čísla 1 až dĺžka ťahu, oddelené čiarkou","1 és a köridő közötti számok, vesszővel"));
        if(d<0||c<0||t<0||v<0||!wOk)return false;
        duration=d;countdown=c;timeoutPenalty=t;violationPenalty=v;warnings=w;return true;
    }
    private void startGame(){
        if(!readSettings(true))return;
        HashSet<String> names=new HashSet<>();
        for(Player p:players){
            p.name=p.name.trim();
            if(p.name.isEmpty()||!names.add(p.name.toLowerCase(Locale.ROOT))){
                Toast.makeText(this,tr("Vyplň jedinečné mená všetkých hráčov.","Adj meg különböző játékosneveket."),Toast.LENGTH_LONG).show();return;
            }
        }
        hideKeyboard();book.start(playerNames(),wall());startRound();
    }
    private void startRound(){
        roundEnded=false;waiting=false;lastNotice="";
        scoreDraft=new String[players.size()];Arrays.fill(scoreDraft,"");
        clock=new TurnClock(players.size(),duration,now());showGame();nextAllowed=now()+350;lastSeconds=-1;save();
        announce(false);handler.removeCallbacks(tick);handler.post(tick);
    }
    private void nextRound(){
        if(game()==null||!current().completed)return;
        game().addRound(current().number+1,wall());startRound();
    }
    private void tabs(){
        LinearLayout tabs=row();
        String[] names=hu?new String[]{"Időmérő","Pontok","Előzmények","Statisztika"}:new String[]{"Časomiera","Body","História","Štatistika"};
        for(int i=0;i<4;i++){
            int index=i;
            Button b=button(names[i],i==page?GREEN:PANEL,i==page?BG:MUTED);b.setTextSize(12);b.setPadding(dp(2),0,dp(2),0);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(43),1);if(i>0)lp.leftMargin=dp(5);tabs.addView(b,lp);
            b.setOnClickListener(v->navigate(index));
        }
        marginAdd(root,tabs,-2,9);
    }
    private void navigate(int index){
        if(index==page)return;
        if(page==0&&game()==null){readSettings(false);save();}
        if(index==0){if(game()==null)showSetup();else returnToClock();}
        else if(index==1){if(game()==null)showSetup();else showScores();}
        else if(index==2)showHistory();else showStats();
    }
    private void showGame(){
        if(game()==null)return;
        page=0;getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);newRoot();
        voiceStatus=null;shownIndex=-1;shownColor=0;
        LinearLayout header=row();
        clockState=label("",15,GREEN,true);header.addView(clockState,new LinearLayout.LayoutParams(0,-2,1));
        Button mute=button(sound?tr("Zvuk zap.","Hang be"):tr("Zvuk vyp.","Hang ki"),PANEL,MUTED);
        header.addView(mute,new LinearLayout.LayoutParams(dp(88),dp(40)));
        mute.setOnClickListener(v->{sound=!sound;if(!sound)cancelSpeech();save();mute.setText(sound?tr("Zvuk zap.","Hang be"):tr("Zvuk vyp.","Hang ki"));});
        Button exit=button(roundEnded?tr("Výsledky","Eredmények"):tr("Koniec kola","Kör vége"),PANEL,TEXT);
        LinearLayout.LayoutParams ep=new LinearLayout.LayoutParams(dp(104),dp(40));ep.leftMargin=dp(7);header.addView(exit,ep);
        exit.setOnClickListener(v->{if(roundEnded)showScores();else askExit();});root.addView(header);
        activeName=label("",38,TEXT,true);activeName.setGravity(Gravity.CENTER);activeName.setMaxLines(2);marginAdd(root,activeName,-2,6);
        activeScore=label("",16,MUTED,true);activeScore.setGravity(Gravity.CENTER);marginAdd(root,activeScore,-2,3);
        face=new ClockFace(this);face.setClickable(true);face.setFocusable(true);
        face.setOnClickListener(v->{if(clock!=null&&clock.running()&&!roundEnded&&now()>=nextAllowed)advance();});
        root.addView(face,new LinearLayout.LayoutParams(-1,0,1));
        penaltyNotice=label("",15,ORANGE,true);penaltyNotice.setGravity(Gravity.CENTER);penaltyNotice.setMaxLines(2);marginAdd(root,penaltyNotice,-2,3);
        nextName=label("",15,MUTED,false);nextName.setGravity(Gravity.CENTER);nextName.setMaxLines(2);marginAdd(root,nextName,-2,5);
        LinearLayout footer=row();
        violationButton=button(tr("Porušenie +","Szabálysértés +")+violationPenalty,0xff653643,TEXT);
        footer.addView(violationButton,new LinearLayout.LayoutParams(0,dp(53),1.1f));
        violationButton.setOnClickListener(v->recordViolation());
        pauseButton=button(tr("Pauza","Szünet"),PANEL,TEXT);
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(0,dp(53),1);pp.leftMargin=dp(8);footer.addView(pauseButton,pp);
        pauseButton.setOnClickListener(v->togglePause());marginAdd(root,footer,-2,9);
        undoTurnButton=button(tr("↶ Vrátiť ťah","↶ Lépés visszavonása"),PANEL,MUTED);
        undoTurnButton.setTextSize(13);marginAdd(root,undoTurnButton,39,6);undoTurnButton.setOnClickListener(v->askUndoTurn());
        tabs();refreshGame();
    }
    private final Runnable tick=new Runnable(){
        public void run(){
            if(clock==null||!clock.running()||roundEnded||page!=0)return;
            long at=now();
            if(clock.expired(at))expire();
            else{
                int s=clock.seconds(at);
                if(s!=lastSeconds){lastSeconds=s;if(s>=1&&(s<=countdown||warningSeconds.contains(s)))announceRemaining(s);}
                refreshGame();
            }
            if(clock!=null&&clock.running()&&!roundEnded&&page==0)handler.postDelayed(this,65);
        }
    };
    private void advance(){
        if(clock==null||!clock.running()||roundEnded)return;
        long at=now();
        if(clock.expired(at)){expire();return;}
        if(!GameBook.manualTurn(current(),clock,at,wall()))return;
        cancelSpeech();lastNotice="";lastSeconds=-1;nextAllowed=at+650;save();refreshGame();announce(false);
    }
    private void expire(){
        if(clock==null||roundEnded||waiting||!GameBook.expire(current(),clock,now(),wall(),timeoutPenalty))return;
        waiting=true;lastNotice=players.get(clock.current()).name+" +"+timeoutPenalty+tr(" bodov za čas"," pont időtúllépésért");
        handler.removeCallbacks(tick);cancelSpeech();if(sound){beep(true);vibrate();announceExpiry();}
        shownIndex=-1;save();refreshGame();
    }
    private void recordViolation(){
        if(clock==null||roundEnded||waiting||!clock.running())return;
        if(clock.expired(now())){expire();return;}
        int player=clock.current();current().add(GameBook.VIOLATION,player,violationPenalty,wall(),false);
        lastNotice=players.get(player).name+" +"+violationPenalty+tr(" za porušenie"," szabálysértésért");
        shownIndex=-1;save();refreshGame();
    }
    private void refreshGame(){
        if(clock==null||face==null||page!=0)return;
        long ms=clock.millis(now());int s=clock.seconds(now());
        float f=(float)ms/clock.durationMs();
        int color=waiting||s<=5?RED:f<=0.25f?ORANGE:f<=0.5f?YELLOW:GREEN;
        int surface=waiting||s<=5?0xff411e2c:f<=0.25f?0xff422b20:f<=0.5f?0xff393521:0xff142e2a;
        if(shownIndex!=clock.current()){
            shownIndex=clock.current();
            activeName.setText(roundEnded?tr("Kolo skončilo","A kör véget ért"):players.get(clock.current()).name);
            activeScore.setText(roundEnded?tr("Kolo ","Kör ")+current().number:game().points(clock.current())+tr(" bodov"," pont"));
            nextName.setText(roundEnded?tr("Výsledky v bodovaní","Eredmények a pontozásnál"):tr("Nasleduje: ","Következő: ")+players.get(clock.nextIndex()).name);
            penaltyNotice.setText(lastNotice);penaltyNotice.setVisibility(lastNotice.isEmpty()?View.GONE:View.VISIBLE);
            undoTurnButton.setEnabled(!waiting&&!roundEnded&&current().reversibleTurn(clock.current())!=null);
            undoTurnButton.setAlpha(undoTurnButton.isEnabled()?1f:0.4f);
        }
        if(shownColor!=color||shownRunning!=clock.running()){
            shownColor=color;shownRunning=clock.running();
            root.setBackgroundColor(roundEnded?BG:surface);getWindow().setStatusBarColor(roundEnded?BG:surface);getWindow().setNavigationBarColor(roundEnded?BG:surface);
            clockState.setText(roundEnded?tr("KONIEC KOLA","KÖR VÉGE"):waiting?tr("ČAS VYPRŠAL","LEJÁRT AZ IDŐ"):clock.running()?tr("NA ŤAHU","JÁTÉKOS"):tr("PAUZA","SZÜNET"));
            clockState.setTextColor(color);face.setClickable(clock.running()&&!roundEnded&&!waiting);
            violationButton.setEnabled(clock.running()&&!waiting&&!roundEnded);violationButton.setAlpha(violationButton.isEnabled()?1f:.45f);
            pauseButton.setEnabled(!roundEnded);pauseButton.setAlpha(roundEnded?.45f:1f);
            pauseButton.setBackground(rounded(waiting?GREEN:PANEL,16));pauseButton.setTextColor(waiting?BG:TEXT);
            pauseButton.setText(clock.running()?tr("Pauza","Szünet"):tr("Pokračovať","Folytatás"));
        }
        face.update(roundEnded?0:s,roundEnded?0:f,color,!clock.running());
    }
    private void pauseGame(){
        if(clock==null||!clock.running())return;
        long at=now();if(clock.expired(at)){expire();return;}
        clock.pause(at);handler.removeCallbacks(tick);cancelSpeech();refreshGame();save();
    }
    private void togglePause(){
        if(clock==null||roundEnded||page!=0)return;
        if(clock.running()){pauseGame();return;}
        if(waiting){
            if(!GameBook.continueExpired(clock,now()))return;
            waiting=false;lastNotice="";shownIndex=-1;cancelSpeech();
        }else clock.resume(now());
        lastSeconds=-1;nextAllowed=now()+350;refreshGame();save();
        if(clock.seconds(now())>countdown)announce(false);
        handler.removeCallbacks(tick);handler.post(tick);
    }
    private void askUndoTurn(){
        if(clock==null||waiting||roundEnded)return;
        GameBook.Event event=current().reversibleTurn(clock.current());if(event==null)return;
        boolean running=clock.running();pauseGame();
        if(waiting){refreshGame();return;}
        AlertDialog d=new AlertDialog.Builder(this).setTitle(tr("Vrátiť posledný ťah?","Visszavonod az utolsó lépést?"))
            .setMessage(tr("Obnoví sa čas predchádzajúceho hráča. Aktuálny rozbehnutý ťah sa nezapočíta.","Az előző játékos ideje visszaáll. A mostani megkezdett lépés nem számít."))
            .setPositiveButton(tr("Vrátiť","Visszavonás"),(a,b)->{
                GameBook.Event e=current().undoTurn(clock.current());if(e==null)return;
                clock=TurnClock.restorePaused(players.size(),duration,e.player,Math.max(1,duration*1000L-e.value),now());
                lastNotice="";shownIndex=-1;shownColor=0;save();refreshGame();if(running)togglePause();
            }).setNegativeButton(tr("Zrušiť","Mégse"),(a,b)->{if(running)togglePause();}).create();
        d.setOnCancelListener(a->{if(running)togglePause();});d.show();
    }
    private void askExit(){
        if(game()==null)return;if(roundEnded){showScores();return;}
        final boolean wasRunning=clock.running();pauseGame();
        AlertDialog d=new AlertDialog.Builder(this).setTitle(tr("Ukončiť kolo?","Befejezed a kört?"))
            .setMessage(tr("Zadaj zvyšné body a potvrď víťaza kola.","Add meg a megmaradt kövek pontjait és a kör győztesét."))
            .setPositiveButton(tr("Koniec kola","Kör vége"),(a,b)->{roundEnded=true;save();showScores();})
            .setNegativeButton(tr("Späť","Vissza"),(a,b)->{if(wasRunning&&!waiting&&page==0)togglePause();}).create();
        d.setOnCancelListener(a->{if(wasRunning&&!waiting&&page==0)togglePause();});d.show();
    }
    private void showScores(){
        if(game()==null){showSetup();return;}
        pauseGame();hideKeyboard();page=1;face=null;voiceStatus=null;handler.removeCallbacks(tick);cancelSpeech();newRoot();
        GameBook.Game g=game();GameBook.Round r=current();
        root.addView(label(tr("Bodovanie","Pontozás"),29,TEXT,true));
        marginAdd(root,label(tr("Kolo ","Kör ")+r.number+"  •  "+(roundEnded?tr("ukončené","befejezve"):waiting?tr("čas vypršal","lejárt az idő"):tr("pozastavené","szünetel")),14,MUTED,false),-2,4);
        String result=r.completed?(r.winner>=0?tr("Víťaz kola: ","Kör győztese: ")+g.names[r.winner]:tr("Kolo bez určeného víťaza","Nincs kijelölt körgyőztes")):tr("Vedie: ","Vezet: ")+leaderNames(g);
        marginAdd(root,label(result,18,GREEN,true),-2,5);
        if(r.completed)marginAdd(root,label(tr("Celkové vedenie: ","Összesített vezető: ")+leaderNames(g),14,MUTED,false),-2,4);
        ScrollView scroll=new ScrollView(this);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));LinearLayout content=column();scroll.addView(content);
        if(!r.completed)marginAdd(content,label(roundEnded?tr("Zvyšné kamene: víťazovi nechaj prázdne alebo zadaj 0. Ostatným zadaj hodnotu.","Megmaradt kövek: a győztesnél hagyd üresen vagy írj 0-t. A többieknél add meg a pontokat."):tr("Ručné body počas kola (neovplyvňujú určenie víťaza).","Kézi pontok a kör közben (nem hatnak a győztes kijelölésére)."),14,MUTED,false),-2,8);
        final EditText[] entries=new EditText[players.size()];
        for(int i=0;i<players.size();i++){
            int pos=i;LinearLayout panel=column();panel.setPadding(dp(12),dp(10),dp(12),dp(10));panel.setBackground(rounded(PANEL,16));
            LinearLayout top=row();
            TextView name=label(g.rank(i)+".  "+g.names[i]+(r.completed&&r.winner==i?"  🏆":""),18,g.rank(i)==1?GREEN:TEXT,true);name.setMaxLines(2);
            top.addView(name,new LinearLayout.LayoutParams(0,-2,1));top.addView(label(String.valueOf(g.points(i)),26,TEXT,true));panel.addView(top);
            LinearLayout bottom=row();
            String summary=tr("Čas: ","Idő: ")+(g.sum(GameBook.TIMEOUT,i)+g.sum(GameBook.LEGACY_TIME,i))+tr("  |  Poruš.: ","  |  Szab.: ")+g.sum(GameBook.VIOLATION,i);
            bottom.addView(label(summary,13,MUTED,false),new LinearLayout.LayoutParams(0,-2,1));
            if(!r.completed){
                EditText points=input(scoreDraft[i],roundEnded?"0":"+0");points.setInputType(InputType.TYPE_CLASS_NUMBER);
                points.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});points.setGravity(Gravity.CENTER);
                points.setContentDescription(g.names[i]+tr(" – body"," – pontok"));entries[i]=points;watch(points,text->scoreDraft[pos]=text);
                bottom.addView(points,new LinearLayout.LayoutParams(dp(82),dp(43)));
            }else bottom.addView(label(tr("Kamene: ","Kövek: ")+r.rack[i],13,MUTED,false));
            marginAdd(panel,bottom,-2,5);marginAdd(content,panel,-2,8);
        }
        gap(content,8);
        if(!r.completed){
            Button add=button(roundEnded?tr("ULOŽIŤ VÝSLEDOK KOLA","KÖR EREDMÉNYÉNEK MENTÉSE"):tr("PRIPOČÍTAŤ BODY","PONTOK HOZZÁADÁSA"),GREEN,BG);
            marginAdd(root,add,51,7);add.setOnClickListener(v->applyPoints(entries));
            if(!roundEnded&&lastManualBatch(r)>=0){
                Button undo=button(tr("Vrátiť posledné ručné body","Utolsó kézi pontok visszavonása"),PANEL,MUTED);
                marginAdd(root,undo,40,5);undo.setOnClickListener(v->undoManual(r));
            }
        }
        LinearLayout actions=row();
        Button secondary=button(r.completed?tr("ĎALŠIE KOLO","KÖVETKEZŐ KÖR"):roundEnded?tr("Späť do kola","Vissza a körbe"):tr("Koniec kola","Kör vége"),r.completed?GREEN:PANEL,r.completed?BG:TEXT);
        actions.addView(secondary,new LinearLayout.LayoutParams(0,dp(48),1));secondary.setOnClickListener(v->{
            if(r.completed)nextRound();else if(roundEnded){roundEnded=false;save();returnToClock();}else askExit();
        });
        Button reset=button(tr("Nová hra / reset","Új játék / nullázás"),PANEL,TEXT);
        LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(0,dp(48),1);rp.leftMargin=dp(7);actions.addView(reset,rp);reset.setOnClickListener(v->askReset());marginAdd(root,actions,-2,7);
        if(r.completed&&!r.legacy){Button edit=button(tr("Opraviť body kola","Kör pontjainak javítása"),PANEL,MUTED);marginAdd(root,edit,39,6);edit.setOnClickListener(v->editRound(g,r));}
        tabs();save();
    }
    private String leaderNames(GameBook.Game g){
        ArrayList<String> names=new ArrayList<>();for(int i=0;i<g.names.length;i++)if(g.rank(i)==1)names.add(g.names[i]);
        return String.join(", ",names)+" ("+g.minimum()+tr(" b.)"," p.)");
    }
    private void applyPoints(EditText[] views){
        int[] values=new int[players.size()];boolean any=false;int blank=0;
        for(int i=0;i<values.length;i++)try{
            String value=scoreDraft[i].trim();if(value.isEmpty())blank++;
            values[i]=value.isEmpty()?0:Integer.parseInt(value);
            if(values[i]<0||values[i]>GameBook.MAX_POINTS)throw new NumberFormatException();any|=values[i]>0;
        }catch(NumberFormatException e){if(views[i]!=null)views[i].setError("0–9999");return;}
        if(!roundEnded){
            if(!any){toast(tr("Zadaj body.","Adj meg pontokat."));return;}
            long at=wall();for(int i=0;i<values.length;i++)if(values[i]>0)current().add(GameBook.MANUAL_POINTS,i,values[i],at,false);
            Arrays.fill(scoreDraft,"");hideKeyboard();save();showScores();return;
        }
        if(blank>1){toast(tr("Vyplň hodnoty všetkých okrem jedného hráča (alebo zadaj 0).","Legfeljebb egy mezőt hagyj üresen (vagy írj 0-t)."));return;}
        if(blank==1&&GameBook.inferredWinner(values)<0){toast(tr("Nejasný víťaz. Zadaj výslovne 0 alebo hodnotu do každého poľa.","Nem egyértelmű győztes. Minden mezőbe írj pontot vagy 0-t."));return;}
        chooseWinner(game(),values,winner->finishRound(values,winner));
    }
    private long lastManualBatch(GameBook.Round r){for(int i=r.events.size()-1;i>=0;i--)if(r.events.get(i).kind==GameBook.MANUAL_POINTS)return r.events.get(i).at;return -1;}
    private void undoManual(GameBook.Round r){
        long at=lastManualBatch(r);if(at<0)return;
        Arrays.fill(scoreDraft,"");for(int i=r.events.size()-1;i>=0;i--){GameBook.Event e=r.events.get(i);if(e.kind==GameBook.MANUAL_POINTS&&e.at==at){scoreDraft[e.player]=String.valueOf(e.value);r.events.remove(i);}}
        save();showScores();
    }
    private void chooseWinner(GameBook.Game g,int[] values,java.util.function.IntConsumer done){
        int inferred=GameBook.inferredWinner(values);if(inferred>=0){done.accept(inferred);return;}
        String[] options=Arrays.copyOf(g.names,g.names.length+1);options[g.names.length]=tr("Bez určeného víťaza","Nincs kijelölt győztes");
        new AlertDialog.Builder(this).setTitle(tr("Nejasný výsledok – vyber víťaza","Nem egyértelmű eredmény – válassz győztest"))
            .setItems(options,(a,b)->done.accept(b==g.names.length?-1:b)).setNegativeButton(tr("Zrušiť","Mégse"),null).show();
    }
    private void recordPartial(){
        if(clock==null||waiting||current().completed)return;
        long spent=clock.durationMs()-clock.millis(now());
        if(spent>0)current().add(GameBook.TURN,clock.current(),spent,wall(),false);
    }
    private void finishRound(int[] values,int winner){
        if(current().completed)return;
        recordPartial();current().complete(values,winner,wall());Arrays.fill(scoreDraft,"");save();hideKeyboard();showScores();announceWinner(game(),current());
    }
    private void askReset(){
        if(game()==null)return;
        new AlertDialog.Builder(this).setTitle(tr("Začať novú hru?","Új játék indítása?"))
            .setMessage(tr("Výsledky tejto hry sa uložia do histórie. Nová hra začne od 0, mená zostanú. Nedokončené kolo ostane nedokončené.","A játék eredményei az előzményekben maradnak. Az új játék 0-ról indul, a nevek megmaradnak. A befejezetlen kör nem lesz lezárt."))
            .setPositiveButton(tr("Nová hra","Új játék"),(a,b)->{pauseGame();recordPartial();book.archive(wall());showSetup();})
            .setNegativeButton(tr("Zrušiť","Mégse"),null).show();
    }
    private void returnToClock(){if(game()==null||clock==null){showSetup();return;}hideKeyboard();save();showGame();}
    private String date(long at){return DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT,hu?Locale.forLanguageTag("hu-HU"):Locale.forLanguageTag("sk-SK")).format(new Date(at));}
    private String time(long millis){long sec=millis/1000;return sec>=60?String.format(Locale.ROOT,"%d:%02d",sec/60,sec%60):String.format(hu?Locale.forLanguageTag("hu-HU"):Locale.forLanguageTag("sk-SK"),"%.1f s",millis/1000.0);}
    private void toast(String text){Toast.makeText(this,text,Toast.LENGTH_LONG).show();}
    private void preparePage(int index){
        pauseGame();hideKeyboard();page=index;face=null;voiceStatus=null;cancelSpeech();handler.removeCallbacks(tick);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);newRoot();
    }
    private LinearLayout scrolling(){
        ScrollView scroll=new ScrollView(this);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));LinearLayout content=column();scroll.addView(content);return content;
    }
    private LinearLayout panel(LinearLayout content){
        LinearLayout panel=column();panel.setPadding(dp(12),dp(12),dp(12),dp(12));panel.setBackground(rounded(PANEL,16));marginAdd(content,panel,-2,9);return panel;
    }
    private void showHistory(){
        preparePage(2);
        LinearLayout head=row();head.addView(label(tr("História hier","Játékelőzmények"),29,TEXT,true),new LinearLayout.LayoutParams(0,-2,1));
        Button backup=button(tr("Záloha","Mentés"),PANEL,MUTED);head.addView(backup,new LinearLayout.LayoutParams(dp(82),dp(40)));
        backup.setOnClickListener(v->backupMenu());root.addView(head);
        LinearLayout content=scrolling();
        if(book.games.isEmpty())marginAdd(content,label(tr("Zatiaľ žiadne hry.","Még nincs játék."),16,MUTED,false),-2,16);
        for(int i=book.games.size()-1;i>=0;i--){
            GameBook.Game g=book.games.get(i);LinearLayout card=panel(content);
            card.addView(label((g==game()?tr("Aktuálna hra","Aktuális játék"):tr("Hra","Játék"))+"  •  "+date(g.started),16,GREEN,true));
            card.addView(label(tr("Najmenej bodov: ","Legkevesebb pont: ")+leaderNames(g),14,MUTED,false));
            for(int j=g.rounds.size()-1;j>=0;j--){
                GameBook.Round r=g.rounds.get(j);
                String winner=r.completed?(r.winner>=0?"🏆 "+g.names[r.winner]:r.legacy?tr("prenesené body","átvitt pontok"):tr("bez víťaza","nincs győztes")):tr("nedokončené","befejezetlen");
                Button detail=button(tr("Kolo ","Kör ")+r.number+" · "+winner+"  ›",0xff293a50,TEXT);detail.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
                marginAdd(card,detail,46,8);detail.setOnClickListener(v->roundDetail(g,r));
                StringBuilder line=new StringBuilder();for(int k=0;k<g.names.length;k++){if(k>0)line.append("  ·  ");line.append(g.names[k]).append(" ").append(r.points(k));}
                marginAdd(card,label(line.toString(),13,MUTED,false),-2,5);
            }
        }
        tabs();save();
    }
    private void roundDetail(GameBook.Game g,GameBook.Round r){
        ScrollView scroll=new ScrollView(this);LinearLayout content=column();content.setPadding(dp(16),dp(8),dp(16),dp(12));scroll.addView(content);
        content.addView(label((r.completed&&r.winner>=0?"🏆 "+g.names[r.winner]+"  ·  ":"")+tr("Čas hry: ","Játékidő: ")+time(r.activeMs()),17,GREEN,true));
        for(int i=0;i<g.names.length;i++){
            String detail=g.names[i]+"   "+r.points(i)+tr(" b."," p.")+"\n"+tr("Kamene: ","Kövek: ")+(r.completed?r.rack[i]:"–")
                +"  ·  "+tr("Čas: ","Idő: ")+(r.sum(GameBook.TIMEOUT,i)+r.sum(GameBook.LEGACY_TIME,i))
                +"  ·  "+tr("Porušenia: ","Szabálysértés: ")+r.sum(GameBook.VIOLATION,i)
                +"\n"+tr("Ťahy: ","Lépések: ")+r.count(GameBook.TURN,i)+"  ·  "+tr("Trvanie: ","Időtartam: ")+time(r.sum(GameBook.TURN,i));
            marginAdd(content,label(detail,15,TEXT,false),-2,10);
        }
        marginAdd(content,label(tr("Zapísané udalosti","Rögzített események"),17,TEXT,true),-2,15);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(tr("Kolo ","Kör ")+r.number).setView(scroll).setPositiveButton(tr("Zavrieť","Bezárás"),null).create();
        boolean found=false;
        for(GameBook.Event e:r.events){
            if(e.kind==GameBook.TURN)continue;found=true;
            String kind=e.kind==GameBook.TIMEOUT?tr("Vypršaný čas","Időtúllépés"):e.kind==GameBook.VIOLATION?tr("Porušenie","Szabálysértés"):e.kind==GameBook.MANUAL_POINTS?tr("Ručné body","Kézi pontok"):tr("Prenesené staré body","Korábbi átvitt pontok");
            LinearLayout row=row();row.addView(label(g.names[e.player]+" +"+e.value+" · "+kind+"\n"+date(e.at),14,MUTED,false),new LinearLayout.LayoutParams(0,-2,1));
            if(e.kind==GameBook.TIMEOUT||e.kind==GameBook.VIOLATION||e.kind==GameBook.MANUAL_POINTS){
                Button delete=button("×",0xff653643,TEXT);row.addView(delete,new LinearLayout.LayoutParams(dp(44),dp(44)));
                delete.setContentDescription(tr("Odstrániť body","Pontok törlése"));delete.setOnClickListener(v->new AlertDialog.Builder(this)
                    .setTitle(tr("Odstrániť túto udalosť?","Törlöd ezt az eseményt?"))
                    .setMessage(g.names[e.player]+" −"+e.value+tr(" bodov"," pont"))
                    .setPositiveButton(tr("Odstrániť","Törlés"),(a,b)->{r.removePenalty(e);save();dialog.dismiss();showHistory();roundDetail(g,r);})
                    .setNegativeButton(tr("Zrušiť","Mégse"),null).show());
            }
            marginAdd(content,row,-2,7);
        }
        if(!found)marginAdd(content,label(tr("Žiadne tresty ani ručné body.","Nincs büntetés vagy kézi pont."),14,MUTED,false),-2,6);
        if(r.completed&&!r.legacy){Button edit=button(tr("Opraviť výsledok kola","Kör eredményének javítása"),PANEL,GREEN);marginAdd(content,edit,47,10);edit.setOnClickListener(v->{dialog.dismiss();editRound(g,r);});}
        dialog.show();
    }
    private void editRound(GameBook.Game g,GameBook.Round r){
        if(r.legacy)return;
        ScrollView scroll=new ScrollView(this);LinearLayout content=column();content.setPadding(dp(16),dp(8),dp(16),dp(8));scroll.addView(content);
        EditText[] values=new EditText[g.names.length];for(int i=0;i<values.length;i++){
            content.addView(label(g.names[i],16,TEXT,true));EditText field=input(String.valueOf(r.rack[i]),"0");field.setInputType(InputType.TYPE_CLASS_NUMBER);values[i]=field;marginAdd(content,field,46,5);gap(content,8);
        }
        AlertDialog d=new AlertDialog.Builder(this).setTitle(tr("Oprava zvyšných bodov","Maradék pontok javítása")).setView(scroll)
            .setPositiveButton(tr("Uložiť","Mentés"),null).setNegativeButton(tr("Zrušiť","Mégse"),null).create();
        d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            int[] n=new int[values.length];for(int i=0;i<n.length;i++){n[i]=number(values[i],r.rack[i],0,GameBook.MAX_POINTS,true);if(n[i]<0)return;}
            d.dismiss();chooseWinner(g,n,winner->{r.complete(n,winner,r.finished);save();if(page==1)showScores();else showHistory();});
        }));d.show();
    }
    private void showStats(){
        preparePage(3);if(game()==null)statsAll=true;root.addView(label(tr("Štatistika hráčov","Játékosstatisztika"),29,TEXT,true));
        LinearLayout controls=row();Button all=button(tr("Všetky hry","Minden játék"),statsAll?GREEN:PANEL,statsAll?BG:TEXT);
        Button curr=button(tr("Táto hra","Ez a játék"),!statsAll?GREEN:PANEL,!statsAll?BG:TEXT);
        controls.addView(all,new LinearLayout.LayoutParams(0,dp(43),1));LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(0,dp(43),1);pp.leftMargin=dp(7);controls.addView(curr,pp);
        curr.setEnabled(game()!=null);if(game()==null)statsAll=true;all.setOnClickListener(v->{statsAll=true;showStats();});curr.setOnClickListener(v->{statsAll=false;showStats();});marginAdd(root,controls,-2,9);
        LinearLayout content=scrolling();ArrayList<GameBook.Stats> stats=book.stats(statsAll?null:game());stats.sort((a,b)->Integer.compare(b.wins,a.wins));
        if(stats.isEmpty())marginAdd(content,label(tr("Zatiaľ bez štatistiky.","Még nincs statisztika."),16,MUTED,false),-2,12);
        for(GameBook.Stats s:stats){
            LinearLayout c=panel(content);c.addView(label(s.name,23,GREEN,true));
            statLine(c,tr("Odohrané / vyhrané kolá","Játszott / megnyert körök"),s.rounds+" / "+s.wins+" ("+(s.rounds==0?"—":Math.round(100.0*s.wins/s.rounds)+"%")+")");
            statLine(c,tr("Body celkom","Összes pont"),String.valueOf(s.points));
            statLine(c,tr("Priemerný ťah","Átlagos lépés"),s.turns==0?"—":time(Math.round(s.averageTurnMs())));
            statLine(c,tr("Najrýchlejší ťah","Leggyorsabb lépés"),s.turns==0?"—":time(s.fastestMs));
            statLine(c,tr("Priemer času za kolo","Átlagos idő körönként"),s.rounds==0?"—":time(Math.round(s.averageRoundMs())));
            statLine(c,tr("Celkový aktívny čas","Összes aktív idő"),time(s.activeMs));statLine(c,tr("Počet ťahov","Lépések száma"),String.valueOf(s.turns));
            statLine(c,tr("Prekročenia / body","Időtúllépés / pontok"),s.timeouts+"× / "+s.timeoutPoints);
            statLine(c,tr("Porušenia / body","Szabálysértés / pontok"),s.violations+"× / "+s.violationPoints);
        }
        marginAdd(content,label(tr("Štatistika času nezahŕňa prestávky. Staré prenesené body nemajú údaje o ťahoch.","Az idők nem tartalmazzák a szüneteket. A régi átvitt pontokhoz nincs lépésadat."),13,MUTED,false),-2,12);
        tabs();save();
    }
    private void backupMenu(){
        if(game()==null&&page==0)readSettings(false);save();
        new AlertDialog.Builder(this).setTitle(tr("Záloha a obnova","Mentés és visszaállítás"))
            .setItems(new String[]{tr("Exportovať históriu a nastavenia","Előzmények és beállítások exportálása"),tr("Importovať zálohu","Mentés importálása")},(a,b)->{
                android.content.Intent intent=new android.content.Intent(b==0?android.content.Intent.ACTION_CREATE_DOCUMENT:android.content.Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(android.content.Intent.CATEGORY_OPENABLE);intent.setType("application/json");
                if(b==0)intent.putExtra(android.content.Intent.EXTRA_TITLE,"Casomiera-backup-"+new java.text.SimpleDateFormat("yyyy-MM-dd",Locale.ROOT).format(new Date())+".json");
                startActivityForResult(intent,b==0?601:602);
            }).setNegativeButton(tr("Zrušiť","Mégse"),null).show();
    }
    @Override protected void onActivityResult(int request,int result,android.content.Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null||(request!=601&&request!=602))return;
        if(request==601)try{
            JSONObject json=new JSONObject();json.put("format","casomiera-backup-v1");
            JSONObject values=new JSONObject();for(java.util.Map.Entry<String,?> entry:prefs.getAll().entrySet()){
                Object v=entry.getValue();if(v instanceof Boolean||v instanceof Number||v instanceof String)values.put(entry.getKey(),v);
            }
            json.put("preferences",values);
            try(java.io.OutputStream out=getContentResolver().openOutputStream(data.getData())){if(out==null)throw new java.io.IOException();out.write(json.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));}
            toast(tr("Záloha uložená.","Mentés elmentve."));
        }catch(Exception e){toast(tr("Zálohu sa nepodarilo uložiť.","A mentés nem sikerült."));}
        else try{
            java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
            try(java.io.InputStream in=getContentResolver().openInputStream(data.getData())){
                if(in==null)throw new java.io.IOException();byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){if(bytes.size()+n>10000000)throw new java.io.IOException();bytes.write(buffer,0,n);}
            }
            JSONObject json=new JSONObject(bytes.toString("UTF-8"));if(!"casomiera-backup-v1".equals(json.getString("format")))throw new IllegalArgumentException();
            JSONObject values=json.getJSONObject("preferences");GameStore.decode(values.getString("gameBook"));
            new AlertDialog.Builder(this).setTitle(tr("Obnoviť zálohu?","Visszaállítod a mentést?"))
                .setMessage(tr("Aktuálne hry a nastavenia nahradí obsah zálohy.","A jelenlegi játékok és beállítások helyére a mentés tartalma kerül."))
                .setPositiveButton(tr("Obnoviť","Visszaállítás"),(a,b)->{
                    SharedPreferences.Editor e=prefs.edit().clear();
                    for(java.util.Iterator<String> it=values.keys();it.hasNext();){String key=it.next();Object value=values.opt(key);
                        if(value instanceof String)e.putString(key,(String)value);
                        else if(value instanceof Boolean)e.putBoolean(key,(Boolean)value);
                        else if(value instanceof Number){if("turnRemaining".equals(key))e.putLong(key,((Number)value).longValue());else e.putInt(key,((Number)value).intValue());}
                    }
                    // Prevent the outgoing Activity from overwriting the restored preferences.
                    restoringBackup=true;e.commit();recreate();
                }).setNegativeButton(tr("Zrušiť","Mégse"),null).show();
        }catch(Exception e){toast(tr("Neplatná záloha.","Érvénytelen mentés."));}
    }
    private void statLine(LinearLayout card,String name,String value){
        LinearLayout row=row();row.addView(label(name,13,MUTED,false),new LinearLayout.LayoutParams(0,-2,1));row.addView(label(value,15,TEXT,true));marginAdd(card,row,-2,7);
    }
    @Override public boolean dispatchTouchEvent(MotionEvent event){
        if(game()==null&&page==0)return super.dispatchTouchEvent(event);
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){downX=event.getX();downY=event.getY();swiping=false;}
        if((action==MotionEvent.ACTION_MOVE||action==MotionEvent.ACTION_UP)&&!swiping){
            float dx=Math.abs(event.getX()-downX),dy=Math.abs(event.getY()-downY);
            if(dx>dp(64)&&dx>dy*1.65f){swiping=true;MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(cancel);cancel.recycle();if(action==MotionEvent.ACTION_MOVE)return true;}
        }
        if(swiping){
            if(action==MotionEvent.ACTION_UP){swiping=false;int index=(page+(event.getX()<downX?1:3))%4;if(game()==null&&index==1)index=event.getX()<downX?2:0;navigate(index);}
            else if(action==MotionEvent.ACTION_CANCEL)swiping=false;return true;
        }
        return super.dispatchTouchEvent(event);
    }

    private Locale speechLocale(){return Locale.forLanguageTag(hu?"hu-HU":"sk-SK");}
    private ArrayList<Voice> voices() {
        ArrayList<Voice> result=new ArrayList<>();
        if(!ttsReady||tts==null)return result;
        try {
            Set<Voice> all=tts.getVoices();
            if(all!=null)for(Voice v:all) {
                Set<String> features=v.getFeatures();
                if(v.getLocale().getLanguage().equals(speechLocale().getLanguage())&&!v.isNetworkConnectionRequired()&&(features==null||!features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)))result.add(v);
            }
            result.sort(Comparator.comparing(Voice::getName));
        }catch(RuntimeException ignored){}
        return result;
    }
    private Voice findVoice(String exact,boolean wantMale) {
        ArrayList<Voice> options=voices();
        for(Voice v:options)if(v.getName().equals(exact))return v;
        for(Voice v:options) {
            String name=v.getName().toLowerCase(Locale.ROOT);
            if(wantMale?(name.contains("male")&&!name.contains("female")):name.contains("female"))return v;
        }
        // Android does not expose standard gender metadata: use a local voice plus pitch
        // unless the user has selected a particular voice or its name explicitly says gender.
        return options.isEmpty()?null:options.get(0);
    }
    private void refreshVoiceStatus(){
        if(voiceStatus==null)return;
        voiceStatus.setText(voices().isEmpty()?tr("Hlas vyžaduje nainštalovaný offline jazyk v nastaveniach Androidu. Čas a alarm fungujú aj bez neho.","A beszédhez telepített offline nyelv kell az Androidban. Az idő és a riasztás enélkül is működik.")
            :tr("Offline hlas je dostupný. Mužský/ženský hlas závisí od nainštalovaných hlasov.","Offline hang elérhető. A férfi/női hang a telepített hangoktól függ."));
    }
    private void voiceSettings() {
        cancelSpeech();
        new AlertDialog.Builder(this).setTitle(tr("Hlasy pre hráčov","Játékosok hangjai"))
            .setItems(new String[]{tr("Mužský hlas – výber a skúška","Férfihang – választás és próba"),tr("Ženský hlas – výber a skúška","Női hang – választás és próba"),tr("Vyskúšať veselý hlas pre chlapca","Vidám fiúhang próbája"),tr("Vyskúšať hlboký komický hlas pre dievča","Mély, vicces lányhang próbája"),tr("Nastavenia hlasu Androidu","Android hangbeállítások")},(d,i)->{
                if(i==0||i==1)chooseVoice(i==0);
                else if(i==2||i==3)speak(tr("Priprav sa, si na ťahu!","Készülj, te következel!"),i==2?2:3,false);
                else {try {startActivity(new android.content.Intent("com.android.settings.TTS_SETTINGS"));}catch(Exception e){Toast.makeText(this,tr("Otvor v Androide nastavenia prevodu textu na reč.","Nyisd meg az Android szövegfelolvasási beállításait."),Toast.LENGTH_LONG).show();}}
            }).setNegativeButton(tr("Zavrieť","Bezárás"),null).show();
    }
    private void chooseVoice(boolean male) {
        ArrayList<Voice> list=voices();
        String[] items=new String[list.size()+1];items[0]=tr("Automaticky (upravená výška hlasu)","Automatikus (hangmagasság módosítva)");
        int selected=0;String saved=male?maleVoice:femaleVoice;
        for(int i=0;i<list.size();i++){items[i+1]=list.get(i).getName();if(list.get(i).getName().equals(saved))selected=i+1;}
        new AlertDialog.Builder(this).setTitle(male?tr("Mužský hlas","Férfihang"):tr("Ženský hlas","Női hang"))
            .setSingleChoiceItems(items,selected,(d,i)->{
                String id=i==0?"":list.get(i-1).getName();if(male)maleVoice=id;else femaleVoice=id;save();
                speak(tr("Teraz si na ťahu!","Most te következel!"),male?1:0,false);
            }).setPositiveButton(tr("Hotovo","Kész"),null).show();
    }
    private boolean speak(String phrase,int kind,boolean count) {
        if(!sound||!ttsReady||tts==null)return false;
        try {
            boolean male=kind==1||kind==3;
            String selected=male?maleVoice:femaleVoice;
            Voice v=findVoice(selected,male);
            if(v==null||tts.setVoice(v)==TextToSpeech.ERROR)return false;
            boolean namedGender=(male?(v.getName().toLowerCase(Locale.ROOT).contains("male")&&!v.getName().toLowerCase(Locale.ROOT).contains("female")):v.getName().toLowerCase(Locale.ROOT).contains("female"));
            float pitch=kind==3?0.68f:kind==2?1.30f:(!selected.isEmpty()||namedGender)?1f:male?0.83f:1.13f;
            tts.setPitch(pitch);tts.setSpeechRate(count?1.16f:1.02f);
            return tts.speak(phrase,TextToSpeech.QUEUE_FLUSH,null,"turn-"+SystemClock.elapsedRealtime())==TextToSpeech.SUCCESS;
        }catch(RuntimeException e){return false;}
    }
    private void cancelSpeech(){speechToken++;if(tts!=null&&ttsReady)try{tts.stop();}catch(RuntimeException ignored){} if(tone!=null)try{tone.stopTone();}catch(RuntimeException ignored){}}
    private void announce(boolean unused){
        if(!sound||clock==null||!clock.running())return;
        final int token=++speechToken;Player p=players.get(clock.current());
        String phrase=hu?p.name+" következik.":"Na ťahu je "+p.name+".";
        if(token==speechToken)speak(phrase,p.kind,false);
    }
    private void announceExpiry(){
        if(!sound)return;final int token=++speechToken;
        handler.postDelayed(()->{if(token==speechToken&&waiting&&clock!=null)speak(tr("Nula. Čas vypršal.","Nulla. Lejárt az idő."),players.get(clock.current()).kind,false);},320);
    }
    private void announceRemaining(int seconds){
        if(!sound||clock==null)return;
        String[] small=hu?new String[]{"nulla","egy","kettő","három","négy","öt"}:new String[]{"nula","jeden","dva","tri","štyri","päť"};
        String number=seconds<=5?small[seconds]:String.valueOf(seconds);
        boolean count=seconds<=countdown;
        String phrase=count?number:hu?number+" másodperc van hátra.":"Zostáva "+number+" sekúnd.";
        if(!speak(phrase,players.get(clock.current()).kind,count))beep(false);
    }
    private void announceWinner(GameBook.Game g,GameBook.Round r){
        if(!sound||r.winner<0||r.winner>=players.size())return;
        speak(hu?"A kör győztese "+g.names[r.winner]+".":"Kolo vyhráva "+g.names[r.winner]+".",players.get(r.winner).kind,false);
    }
    private void beep(boolean end){if(tone!=null)try{tone.startTone(end?ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD:ToneGenerator.TONE_PROP_BEEP,end?300:110);}catch(RuntimeException ignored){}}
    private void vibrate(){
        try{Vibrator v=(Vibrator)getSystemService(VIBRATOR_SERVICE);if(v!=null&&v.hasVibrator()){
            if(Build.VERSION.SDK_INT>=26)v.vibrate(VibrationEffect.createOneShot(250,VibrationEffect.DEFAULT_AMPLITUDE));else v.vibrate(250);
        }}catch(RuntimeException ignored){}
    }

    @Override protected void onPause(){super.onPause();if(restoringBackup){handler.removeCallbacks(tick);cancelSpeech();return;}if(clock!=null){pauseGame();save();}else{if(page==0)readSettings(false);save();cancelSpeech();}}
    @Override protected void onResume(){super.onResume();if(updater!=null)updater.resumeInstall();}
    @Override public void onBackPressed(){if(page!=0)navigate(0);else if(game()!=null){if(roundEnded)showScores();else askExit();}else super.onBackPressed();}
    @Override protected void onDestroy(){
        destroyed=true;if(updater!=null)updater.close();handler.removeCallbacksAndMessages(null);if(tts!=null){tts.stop();tts.shutdown();}if(tone!=null)tone.release();super.onDestroy();
    }

    private class ClockFace extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect=new RectF();
        private int seconds=60, color=GREEN; private float fraction=1;private boolean paused;
        ClockFace(Context c){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);}
        void update(int s,float f,int col,boolean stop){
            if(getContentDescription()==null||seconds!=s||paused!=stop)setContentDescription(tr("Zostáva ","Hátralévő idő: ")+s+tr(" sekúnd"," másodperc")+(stop?"":tr(". Ťukni pre ďalšieho hráča.",". Érintsd meg a következő játékoshoz.")));
            seconds=s;fraction=f;color=col;paused=stop;invalidate();
        }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float w=getWidth(),h=getHeight(),r=Math.max(0,Math.min(w,h)*0.43f),cx=w/2,cy=h/2;
            if(r<10)return;
            rect.set(cx-r,cy-r,cx+r,cy+r);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(dp(9),r*0.095f));p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0x33ffffff);c.drawCircle(cx,cy,r,p);p.setColor(color);c.drawArc(rect,-90,360*fraction,false,p);
            p.setStyle(Paint.Style.FILL);p.setColor(TEXT);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
            String digits=String.format(Locale.ROOT,"%02d:%02d",seconds/60,seconds%60);
            p.setTextSize(r*0.62f);
            float width=p.measureText(digits);if(width>r*1.65f)p.setTextSize(p.getTextSize()*r*1.65f/width);
            c.drawText(digits,cx,cy-(p.ascent()+p.descent())/2-dp(7),p);
            p.setColor(color);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(Math.max(dp(12),r*0.10f));
            String caption=roundEnded?tr("KONIEC KOLA","KÖR VÉGE"):waiting?tr("ČAS VYPRŠAL","LEJÁRT AZ IDŐ"):paused?tr("POZASTAVENÉ","SZÜNET"):tr("ŤUKNI PRE ĎALŠIEHO","ÉRINTSD MEG A VÁLTÁSHOZ");
            float captionWidth=p.measureText(caption);
            if(captionWidth>r*1.6f)p.setTextSize(p.getTextSize()*r*1.6f/captionWidth);
            c.drawText(caption,cx,cy+r*0.36f,p);
        }
    }
}
