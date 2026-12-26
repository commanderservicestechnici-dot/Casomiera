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
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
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
    private EditText durationField;
    private TextView activeName, nextName, clockState, voiceStatus;
    private Button pauseButton, nextButton;
    private ClockFace face;
    private TextToSpeech tts;
    private ToneGenerator tone;
    private boolean ttsReady, destroyed, sound = true, hu;
    private int duration = 60, lastSeconds = -1, speechToken;
    private int shownIndex=-1, shownColor=0;
    private boolean shownRunning;
    private long nextAllowed;
    private TurnClock clock;
    private String maleVoice = "", femaleVoice = "";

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
        showSetup();
    }

    private void load() {
        hu = prefs.getBoolean("hu", false);
        sound = prefs.getBoolean("sound", true);
        duration = Math.max(10, Math.min(600, prefs.getInt("duration",60)));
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
    }

    private void save() {
        JSONArray a=new JSONArray();
        try { for (Player p:players) { JSONObject o=new JSONObject(); o.put("name",p.name); o.put("kind",p.kind); a.put(o); } }
        catch (Exception ignored) {}
        prefs.edit().putString("players",a.toString()).putBoolean("hu",hu).putBoolean("sound",sound)
            .putInt("duration",duration).putString("male_"+hu,maleVoice).putString("female_"+hu,femaleVoice).apply();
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
        clock=null;
        handler.removeCallbacks(tick);
        cancelSpeech();
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        newRoot();
        LinearLayout header=row();
        TextView title=label(tr("Časomiera","Játékidő"),30,TEXT,true);
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        Button language=button(hu?"HU / SK":"SK / HU",PANEL,MUTED);
        header.addView(language,new LinearLayout.LayoutParams(dp(88),dp(42)));
        language.setOnClickListener(v->{
            readDuration(false); save(); hu=!hu;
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
        gap(content,14);
        Switch sw=new Switch(this); sw.setText(tr("Hlas, alarm a odpočítavanie","Hang, riasztás és visszaszámlálás")); sw.setTextColor(TEXT); sw.setChecked(sound);
        sw.setOnCheckedChangeListener((b,on)->{sound=on;save();}); marginAdd(content,sw,48,0);
        Button speech=button(tr("Nastaviť a vyskúšať hlasy","Hangok beállítása és próbája"),PANEL,TEXT);
        marginAdd(content,speech,48,8); speech.setOnClickListener(v->voiceSettings());
        voiceStatus=label("",13,MUTED,false); marginAdd(content,voiceStatus,-2,8); refreshVoiceStatus();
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

    private boolean readDuration(boolean validate) {
        if(durationField==null)return true;
        try { int x=Integer.parseInt(durationField.getText().toString().trim()); if(x<10||x>600)throw new NumberFormatException(); duration=x; return true; }
        catch(NumberFormatException e){if(validate)durationField.setError(tr("Zadaj 10 až 600","10 és 600 között"));return false;}
    }
    private void startGame() {
        if(!readDuration(true))return;
        for(Player p:players) if(p.name.trim().isEmpty()){Toast.makeText(this,tr("Vyplň všetky mená hráčov.","Töltsd ki az összes nevet."),Toast.LENGTH_SHORT).show();return;}
        for(Player p:players)p.name=p.name.trim();
        hideKeyboard();save();
        clock=new TurnClock(players.size(),duration,now());
        showGame(); nextAllowed=now()+350; lastSeconds=-1; announce(false); handler.post(tick);
    }

    private void showGame() {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        newRoot(); voiceStatus=null; shownIndex=-1; shownColor=0;
        LinearLayout header=row();
        clockState=label(tr("NA ŤAHU","JÁTÉKOS"),15,GREEN,true);
        header.addView(clockState,new LinearLayout.LayoutParams(0,-2,1));
        Button exit=button(tr("Ukončiť","Befejezés"),PANEL,MUTED);header.addView(exit,new LinearLayout.LayoutParams(dp(100),dp(42)));exit.setOnClickListener(v->askExit());
        root.addView(header);
        activeName=label("",40,TEXT,true);activeName.setGravity(Gravity.CENTER);activeName.setMaxLines(2);
        marginAdd(root,activeName,-2,8);
        face=new ClockFace(this); root.addView(face,new LinearLayout.LayoutParams(-1,0,1));
        nextName=label("",16,MUTED,false);nextName.setGravity(Gravity.CENTER); nextName.setMaxLines(2);
        marginAdd(root,nextName,-2,6);
        nextButton=button(tr("ĎALŠÍ HRÁČ  ›","KÖVETKEZŐ  ›"),GREEN,BG);nextButton.setTextSize(26);
        marginAdd(root,nextButton,84,12);nextButton.setOnClickListener(v->{if(clock!=null&&clock.running()&&now()>=nextAllowed)advance(false);});
        LinearLayout footer=row();
        pauseButton=button(tr("Pauza","Szünet"),PANEL,TEXT);footer.addView(pauseButton,new LinearLayout.LayoutParams(0,dp(52),1));pauseButton.setOnClickListener(v->togglePause());
        Button mute=button(sound?tr("Zvuk zap.","Hang be"):tr("Zvuk vyp.","Hang ki"),PANEL,TEXT);
        LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(0,dp(52),1);mp.leftMargin=dp(10);footer.addView(mute,mp);
        mute.setOnClickListener(v->{sound=!sound;if(!sound)cancelSpeech();save();mute.setText(sound?tr("Zvuk zap.","Hang be"):tr("Zvuk vyp.","Hang ki"));});
        marginAdd(root,footer,-2,10);
        refreshGame();
    }

    private final Runnable tick=new Runnable() {
        public void run(){
            if(clock==null||!clock.running())return;
            if(clock.expired(now()))advance(true);
            else {
                int s=clock.seconds(now());
                if(s!=lastSeconds){lastSeconds=s;if(s>=1&&s<=5)sayNumber(s);}
                refreshGame();
            }
            if(clock!=null&&clock.running())handler.postDelayed(this,65);
        }
    };

    private void advance(boolean timeout) {
        if(clock==null||!clock.running()) return;
        cancelSpeech(); if(timeout&&sound) { beep(true); vibrate(); }
        clock.next(now());lastSeconds=-1;nextAllowed=now()+650;refreshGame();
        announce(timeout);
    }
    private void refreshGame() {
        if(clock==null||face==null)return;
        long ms=clock.millis(now()); int s=clock.seconds(now());
        float f=(float)ms/clock.durationMs();
        int color=s<=5?RED:f<=0.25f?ORANGE:f<=0.5f?YELLOW:GREEN;
        int surface=s<=5?0xff411e2c:f<=0.25f?0xff422b20:f<=0.5f?0xff393521:0xff142e2a;
        if(shownIndex!=clock.current()) {
            shownIndex=clock.current();
            activeName.setText(players.get(clock.current()).name);
            nextName.setText(tr("Nasleduje: ","Következő: ")+players.get(clock.nextIndex()).name);
        }
        if(shownColor!=color||shownRunning!=clock.running()) {
            shownColor=color;shownRunning=clock.running();
            root.setBackgroundColor(surface);getWindow().setStatusBarColor(surface);getWindow().setNavigationBarColor(surface);
            clockState.setText(clock.running()?tr("NA ŤAHU","JÁTÉKOS"):tr("PAUZA","SZÜNET"));clockState.setTextColor(color);
            nextButton.setBackground(rounded(color,20));nextButton.setEnabled(clock.running());nextButton.setAlpha(clock.running()?1f:0.45f);
            pauseButton.setText(clock.running()?tr("Pauza","Szünet"):tr("Pokračovať","Folytatás"));
        }
        face.update(s,f,color,!clock.running());
    }
    private void pauseGame() {
        if(clock==null||!clock.running())return;
        clock.pause(now());handler.removeCallbacks(tick);cancelSpeech();refreshGame();
    }
    private void togglePause() {
        if(clock==null)return;
        if(clock.running())pauseGame();
        else {clock.resume(now());lastSeconds=-1;nextAllowed=now()+350;refreshGame(); if(clock.seconds(now())>5)announce(false);handler.removeCallbacks(tick);handler.post(tick);}
    }
    private void askExit() {
        if(clock==null)return;
        final boolean wasRunning=clock.running();pauseGame();
        AlertDialog d=new AlertDialog.Builder(this).setTitle(tr("Ukončiť hru?","Befejezed a játékot?"))
            .setMessage(tr("Mená a nastavenia zostanú uložené.","A nevek és beállítások megmaradnak."))
            .setPositiveButton(tr("Ukončiť","Befejezés"),(a,b)->showSetup())
            .setNegativeButton(tr("Späť","Vissza"),(a,b)->{if(wasRunning&&clock!=null&&!clock.running())togglePause();}).create();
        d.setOnCancelListener(a->{if(wasRunning&&clock!=null&&!clock.running())togglePause();});d.show();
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
    private void announce(boolean timeout) {
        if(!sound||clock==null)return;
        final int token=++speechToken;
        Player p=players.get(clock.current());
        String phrase=(timeout?tr("Nula. ","Nulla. "):"")+(hu?p.name+" következik.":"Na ťahu je "+p.name+".");
        Runnable say=()->{if(token==speechToken&&clock!=null&&clock.running()&&sound)speak(phrase,p.kind,false);};
        if(timeout)handler.postDelayed(say,320);else say.run();
    }
    private void sayNumber(int seconds){
        if(!sound||clock==null)return;
        String[] numbers=hu?new String[]{"nulla","egy","kettő","három","négy","öt"}:new String[]{"nula","jeden","dva","tri","štyri","päť"};
        if(!speak(numbers[seconds],players.get(clock.current()).kind,true))beep(false);
    }
    private void beep(boolean end){if(tone!=null)try{tone.startTone(end?ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD:ToneGenerator.TONE_PROP_BEEP,end?300:110);}catch(RuntimeException ignored){}}
    private void vibrate(){
        try{Vibrator v=(Vibrator)getSystemService(VIBRATOR_SERVICE);if(v!=null&&v.hasVibrator()){
            if(Build.VERSION.SDK_INT>=26)v.vibrate(VibrationEffect.createOneShot(250,VibrationEffect.DEFAULT_AMPLITUDE));else v.vibrate(250);
        }}catch(RuntimeException ignored){}
    }

    @Override protected void onPause(){super.onPause();if(clock!=null)pauseGame();else{readDuration(false);save();cancelSpeech();}}
    @Override public void onBackPressed(){if(clock!=null)askExit();else super.onBackPressed();}
    @Override protected void onDestroy(){
        destroyed=true;handler.removeCallbacksAndMessages(null);if(tts!=null){tts.stop();tts.shutdown();}if(tone!=null)tone.release();super.onDestroy();
    }

    private class ClockFace extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect=new RectF();
        private int seconds=60, color=GREEN; private float fraction=1;private boolean paused;
        ClockFace(Context c){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);}
        void update(int s,float f,int col,boolean stop){
            if(getContentDescription()==null||seconds!=s||paused!=stop)setContentDescription(tr("Zostáva ","Hátralévő idő: ")+s+tr(" sekúnd"," másodperc"));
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
            String digits=seconds>=60?String.format(Locale.ROOT,"%d:%02d",seconds/60,seconds%60):String.format(Locale.ROOT,"00:%02d",seconds);
            p.setTextSize(r*0.62f);
            float width=p.measureText(digits);if(width>r*1.65f)p.setTextSize(p.getTextSize()*r*1.65f/width);
            c.drawText(digits,cx,cy-(p.ascent()+p.descent())/2-dp(7),p);
            p.setColor(color);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(Math.max(dp(12),r*0.10f));
            c.drawText(paused?tr("POZASTAVENÉ","SZÜNET"):tr("ZOSTÁVA","HÁTRA VAN"),cx,cy+r*0.36f,p);
        }
    }
}
