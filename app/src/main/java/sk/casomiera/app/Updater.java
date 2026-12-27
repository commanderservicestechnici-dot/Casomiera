package sk.casomiera.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Checks public GitHub releases; only installs APKs signed by the installed app's certificate. */
final class Updater {
    static final String REPO="commanderservicestechnici-dot/Casomiera";
    static final String API="https://api.github.com/repos/"+REPO+"/releases/latest";
    static final String PREFIX="https://github.com/"+REPO+"/releases/download/";
    private final Activity activity;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private boolean hu,checking,closed,pending;
    Updater(Activity activity,boolean hu){this.activity=activity;this.hu=hu;}
    void setHungarian(boolean value){hu=value;}
    private String tr(String sk,String h){return hu?h:sk;}
    private void toast(String message){if(!closed)Toast.makeText(activity,message,Toast.LENGTH_LONG).show();}
    private static int compare(String a,String b){
        try{
            String[] x=a.replaceFirst("^[vV]","").split("\\."),y=b.replaceFirst("^[vV]","").split("\\.");
            for(int i=0;i<Math.max(x.length,y.length);i++){
                int m=i<x.length?Integer.parseInt(x[i]):0,n=i<y.length?Integer.parseInt(y[i]):0;if(m!=n)return Integer.compare(m,n);
            }
            return 0;
        }catch(Exception e){return 0;}
    }
    private static HttpURLConnection connect(String address) throws Exception{
        URL url=new URL(address);if(!"https".equals(url.getProtocol()))throw new IOException("HTTPS required");
        HttpURLConnection c=(HttpURLConnection)url.openConnection();c.setConnectTimeout(12000);c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent","Casomiera-Android");return c;
    }
    void check(boolean manual){
        if(closed||checking)return;checking=true;
        worker.execute(()->{
            String error=null,version=null,download=null;
            try{
                PackageInfo installed=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0);
                HttpURLConnection c=connect(API);
                try{
                    c.setRequestProperty("Accept","application/vnd.github+json");int status=c.getResponseCode();
                    if(status==404)error=tr("Zatiaľ nie je zverejnené podpísané vydanie.","Még nincs közzétett aláírt kiadás.");
                    else if(status!=200)throw new IOException("HTTP "+status);
                    else{
                        ByteArrayOutputStream data=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){copyBounded(in,data,2_000_000);}
                        JSONObject release=new JSONObject(data.toString("UTF-8"));String tag=release.getString("tag_name");
                        if(compare(tag,installed.versionName)>0&&!release.optBoolean("draft")&&!release.optBoolean("prerelease")){
                            JSONArray assets=release.getJSONArray("assets");
                            for(int i=0;i<assets.length();i++){
                                JSONObject asset=assets.getJSONObject(i);String uri=asset.optString("browser_download_url","");
                                if(asset.optString("name").endsWith(".apk")&&uri.startsWith(PREFIX)){version=tag;download=uri;break;}
                            }
                        }
                    }
                }finally{c.disconnect();}
            }catch(Exception e){error=tr("Aktualizáciu sa nepodarilo overiť.","A frissítés ellenőrzése nem sikerült.");}
            String v=version,url=download,message=error;
            ui.post(()->{checking=false;if(closed)return;if(v!=null&&url!=null)
                new AlertDialog.Builder(activity).setTitle(tr("Dostupná verzia ","Új verzió: ")+v)
                    .setMessage(tr("Stiahnuť aktualizáciu z GitHubu? Android pred inštaláciou vyžiada potvrdenie.","Letöltöd a frissítést a GitHubról? Az Android telepítés előtt jóváhagyást kér."))
                    .setPositiveButton(tr("Stiahnuť","Letöltés"),(a,b)->download(url)).setNegativeButton(tr("Neskôr","Később"),null).show();
                else if(manual)toast(message!=null?message:tr("Používaš aktuálnu verziu.","A jelenlegi verzió naprakész."));
            });
        });
    }
    private static void copyBounded(InputStream in,OutputStream out,long limit) throws IOException{
        byte[] buffer=new byte[16384];long total=0;int n;while((n=in.read(buffer))!=-1){total+=n;if(total>limit)throw new IOException("Too large");out.write(buffer,0,n);}
    }
    private void download(String address){
        if(closed||checking||!address.startsWith(PREFIX))return;checking=true;toast(tr("Sťahujem aktualizáciu…","Frissítés letöltése…"));
        worker.execute(()->{
            File temp=new File(activity.getCacheDir(),"update-pending.apk"),apk=new File(activity.getCacheDir(),"update.apk");
            String error=null;
            try{
                HttpURLConnection c=connect(address);c.setInstanceFollowRedirects(true);
                try{
                    if(c.getResponseCode()!=200||!"https".equals(c.getURL().getProtocol()))throw new IOException("Download failed");
                    try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(temp)){copyBounded(in,out,150_000_000);}
                }finally{c.disconnect();}
                if(!verified(temp))throw new SecurityException("Signature or version");
                if(apk.exists()&&!apk.delete())throw new IOException();
                if(!temp.renameTo(apk))throw new IOException();
            }catch(SecurityException e){error=tr("Podpis aktualizácie sa nezhoduje. Potrebný je stabilný podpisový kľúč.","A frissítés aláírása eltér. Állandó aláírókulcs szükséges.");}
            catch(Exception e){error=tr("Stiahnutie aktualizácie zlyhalo.","A frissítés letöltése sikertelen.");}
            finally{temp.delete();}
            String message=error;ui.post(()->{checking=false;if(closed)return;if(message!=null)toast(message);else requestInstall();});
        });
    }
    private boolean verified(File file) throws Exception{
        PackageManager pm=activity.getPackageManager();
        int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
        PackageInfo installed=pm.getPackageInfo(activity.getPackageName(),flags),candidate=pm.getPackageArchiveInfo(file.getAbsolutePath(),flags);
        if(candidate==null||!installed.packageName.equals(candidate.packageName))return false;
        long before=Build.VERSION.SDK_INT>=28?installed.getLongVersionCode():installed.versionCode;
        long after=Build.VERSION.SDK_INT>=28?candidate.getLongVersionCode():candidate.versionCode;
        if(after<=before)return false;
        if(Build.VERSION.SDK_INT>=28){
            if(installed.signingInfo==null||candidate.signingInfo==null)return false;
            return Arrays.equals(installed.signingInfo.getApkContentsSigners(),candidate.signingInfo.getApkContentsSigners());
        }
        return installed.signatures!=null&&Arrays.equals(installed.signatures,candidate.signatures);
    }
    private void requestInstall(){
        if(closed)return;
        if(!activity.getPackageManager().canRequestPackageInstalls()){
            new AlertDialog.Builder(activity).setTitle(tr("Povoliť inštaláciu","Telepítés engedélyezése"))
                .setMessage(tr("Povoľ inštaláciu z aplikácie Časomiera. Potom sa vráť späť.","Engedélyezd a telepítést a Játékidő alkalmazásból, majd térj vissza."))
                .setPositiveButton(tr("Nastavenia","Beállítások"),(a,b)->{try{pending=true;activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())));}catch(Exception e){pending=false;toast(tr("Inštalácia nie je povolená.","Telepítés nem engedélyezett."));}})
                .setNegativeButton(tr("Zrušiť","Mégse"),null).show();return;
        }
        try{
            Uri uri=Uri.parse("content://"+activity.getPackageName()+".updates/update.apk");
            Intent i=new Intent(Intent.ACTION_VIEW);i.setDataAndType(uri,"application/vnd.android.package-archive");i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(i);
        }catch(Exception e){toast(tr("Inštalátor sa nepodarilo otvoriť.","A telepítő nem nyitható meg."));}
    }
    void resumeInstall(){if(pending){pending=false;if(activity.getPackageManager().canRequestPackageInstalls())requestInstall();}}
    void close(){closed=true;worker.shutdownNow();ui.removeCallbacksAndMessages(null);}
}
