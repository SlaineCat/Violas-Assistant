package viola;

import java.time.*;
import mindustry.content.Planets;
import static viola.Checks.check;
import static viola.SnapshotIndex.*;

final class QuickChecks {
    static void run(){
        var now=LocalDateTime.of(2026,12,23,14,10);
        check(time(now.minusSeconds(5),now,true).equals("5秒前"),"seconds");
        check(time(now.minusMinutes(5),now,true).equals("5分钟前"),"minutes");
        check(time(now.minusHours(3),now,true).equals("3小时前"),"hours");
        check(time(now.minusYears(1),now,true).equals("1年前"),"year");
        check(time(now.minusYears(2).minusDays(1),now,true).equals("2024年12月22日 14:10"),"old absolute");
        check(time(now.minusHours(2),now,false).equals("12:10"),"today");
        check(time(now.minusDays(1),now,false).equals("22日 14:10"),"same month");
        check(time(now.minusMonths(2),now,false).equals("10月23日 14:10"),"same year");
        check(playtime(75*60000L).equals("1:15"),"playtime");
        check(label("20261223-224157-280_区块226-波次6.msav",226,6).isEmpty(),"remove repeated sector and wave");
        check(label("20261223-224157-280_防线测试.msav",226,6).equals("防线测试"),"preserve name");
        check(sectorName(Planets.serpulo.sectors.get(226)).equals("Serpulo · #226"),"unnamed sector");
        check(Multiplayer.authority(false,false,false)&&Multiplayer.authority(true,true,false)
            &&!Multiplayer.authority(true,false,true)&&!Multiplayer.authority(true,true,true)
            &&!Multiplayer.authority(true,false,false),"only single player or an unambiguous host");
    }
}
