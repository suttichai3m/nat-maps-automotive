package app.morphe.extension.mapsautomotive.patches;

/** Panel order is independent of the legacy NAV/BYD bit mask. */
final class NatCockpitLayout {
    static final String DEFAULT_ORDER = "MND";
    private static final int SIDE_DIVISOR = 5;
    static final char MAP='M', NAV='N', DASH='D', CONTROL='C';
    final String order;
    private NatCockpitLayout(String order){this.order=order;}
    static NatCockpitLayout parse(String order){
        if(order==null||order.length()<1||order.length()>3||order.indexOf(MAP)<0)return new NatCockpitLayout("MD");
        for(int i=0;i<order.length();i++)if("MNDC".indexOf(order.charAt(i))<0||order.indexOf(order.charAt(i))!=i)
            return new NatCockpitLayout("MD");
        return new NatCockpitLayout(order);
    }
    static NatCockpitLayout legacy(int flags){
        return parse("M"+((flags&1)!=0?"N":"")+((flags&2)!=0?"D":""));
    }
    int flags(){return (has(NAV)?1:0)|(has(DASH)?2:0);}
    boolean has(char panel){return order.indexOf(panel)>=0;}
    int width(int total,char panel){
        if(!has(panel))return 0;
        int side=total/SIDE_DIVISOR;
        return panel==MAP?total-(order.length()-1)*side:side;
    }
    int left(int total,char panel){
        int x=0;
        for(int i=0;i<order.length()&&order.charAt(i)!=panel;i++)x+=width(total,order.charAt(i));
        return x;
    }
    NatCockpitLayout replace(char from,char to){
        if(from==MAP||to==MAP||!has(from)||from==to)return this;
        if(has(to)){
            char[] next=order.toCharArray();next[order.indexOf(from)]=to;next[order.indexOf(to)]=from;
            return parse(new String(next));
        }
        return parse(order.replace(from,to));
    }
    NatCockpitLayout toggleNavigation(){
        if(has(NAV))return parse(order.replace("N",""));
        return order.length()<3?parse(order+"N"):replace(has(CONTROL)?CONTROL:DASH,NAV);
    }
    boolean fits(int w,int h,int minMap,int minSide){
        return w>h&&h>0&&width(w,MAP)>=minMap&&(order.length()==1||w/SIDE_DIVISOR>=minSide);
    }
}
