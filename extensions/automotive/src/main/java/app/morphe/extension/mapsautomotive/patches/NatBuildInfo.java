package app.morphe.extension.mapsautomotive.patches;

import android.content.Context;
import android.content.pm.PackageManager;
import app.morphe.extension.BuildConfig;

final class NatBuildInfo {
    static String release(){return BuildConfig.NAT_RELEASE;}
    static String summary(Context context){
        String base="N/A";
        try{
            String name=context.getPackageManager().getPackageInfo(context.getPackageName(),0).versionName;
            if(name!=null&&!name.isEmpty())base=name;
        }catch(PackageManager.NameNotFoundException ignored){}
        return "NAT "+release()+"\nGoogle Maps base: "+base+"\nAndroid versionCode: "+UpdateCheck.installedCode(context)
                +"\nBuild UTC: "+BuildConfig.NAT_BUILD_DATE+"\nCommit: "+BuildConfig.NAT_BUILD_COMMIT;
    }
}
