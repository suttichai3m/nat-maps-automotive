package app.morphe.extension.mapsautomotive.patches;

final class NatSignatureIntelligenceTest {
    private static void check(boolean test){if(!test)throw new AssertionError();}
    public static void main(String[] args){
        NatDashboardModel m=new NatDashboardModel();
        check(m.visible().get(0).equals("arrival"));
        m.move("todayRate","range");check(m.visible().indexOf("todayRate")<m.visible().indexOf("range"));
        m.move("arrival","tariff");check(m.visible().indexOf("arrival")==m.visible().indexOf("tariff")-1);
        m.visible("arrival",false);check(!m.visible().contains("arrival"));
        m.group(3,true);check(m.visible().contains("fl")&&m.visible().contains("rr"));
        m.group(3,false);check(!m.visible().contains("fl"));
        NatDashboardModel restored=new NatDashboardModel();restored.restore(m.packedOrder(),m.packedEnabled());
        check(restored.visible().equals(m.visible()));
        restored.restore("unknown,power,power","unknown");check(restored.visible().isEmpty());
        restored.migratePinnedBatteries();check(restored.visible().size()==2&&restored.visible().containsAll(java.util.Arrays.asList("arrival","soc")));
        m.apply(4);check(m.visible().size()==NatDashboardModel.ITEMS.length);
        NatNoticeBoard board=new NatNoticeBoard();
        board.observe("gps",true,"GPS",1,10,20);
        board.observe("alarm",true,"OEM warning",4,10,10);
        check(board.top(11).message.equals("OEM warning"));
        board.observe("alarm",true,"OEM warning",4,18,10);
        check(board.top(20).message.equals("GPS"));
        board.observe("gps",false,"GPS",1,21,20);check(board.top(21)==null);
        board.fire("recovery","Recovered",1,40,8);check(board.top(47)!=null&&board.top(48)==null);
        System.out.println("PASS dashboard ordering, presets, persisted choices and notification priority/expiry");
    }
}
