package app.morphe.extension.mapsautomotive.patches;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class NatAliCommand {
    private static final String PREFIX = "(?iu)^(?:(?:hey\\s+)?ali\\b|อาลี)[\\s,，:]*";
    private static final Pattern DESTINATION = Pattern.compile(
            "(?iu)^(?:พาฉันไป(?:ที่)?|พาไป(?:ที่)?|นำทางไป(?:ที่)?|navigate to |take me to )\\s*(.{1,120})$");
    private static final Pattern RATE = Pattern.compile(
            "(?iu)^(?:ตั้งค่าไฟ(?:เป็น)?|set (?:electricity price|tariff)(?: to)?)\\s*([0-9]{1,3}(?:[.,][0-9]{1,2})?)\\s*(?:บาทต่อ(?:หน่วย|กิโลวัตต์ชั่วโมง)|baht per kwh|thb/kwh)$");
    private NatAliCommand() {}

    static String normalize(String input) {
        return input.trim().replaceFirst(PREFIX,"").replaceAll("[?？!。]+$","").trim().toLowerCase(Locale.ROOT);
    }

    static boolean matches(String value,String... options){
        for(String option:options)if(value.equals(option))return true;
        return false;
    }

    static boolean has(String value,String... options){
        for(String option:options){
            int i=value.indexOf(option);
            if(i<0)continue;
            if(option.charAt(0)>127)return true;
            while(i>=0){
                int end=i+option.length();
                if((i==0||!asciiWord(value.charAt(i-1)))&&(end==value.length()||!asciiWord(value.charAt(end))))return true;
                i=value.indexOf(option,i+1);
            }
        }
        return false;
    }

    private static boolean asciiWord(char c){return c>='a'&&c<='z'||c>='0'&&c<='9';}

    static String destination(String input) {
        Matcher match=DESTINATION.matcher(input.trim().replaceFirst(PREFIX,""));
        if(!match.matches())return null;
        String place=match.group(1).trim();
        return place.isEmpty()||place.matches(".*[\\p{Cntrl}].*")?null:place;
    }

    static double tariff(String input) {
        Matcher match=RATE.matcher(input);
        if(!match.matches())return Double.NaN;
        double value=Double.parseDouble(match.group(1).replace(',','.'));
        return NatDailyMath.validRate(value)?value:Double.NaN;
    }
}
