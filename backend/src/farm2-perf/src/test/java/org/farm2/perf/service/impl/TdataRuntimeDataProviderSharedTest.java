package org.farm2.perf.service.impl;

import org.farm2.perf.domain.PerfTdata;
import org.farm2.perf.domain.PerfTdataGroup;
import org.farm2.perf.engine.model.RawTicket;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * F7-S2 试算侧 Provider 共评票解析：DATAJSON.sharedTickets → sharedVotesOf 桶分。
 */
class TdataRuntimeDataProviderSharedTest {

    private PerfTdataGroup groupRow(String dataJson) {
        PerfTdataGroup row = new PerfTdataGroup();
        row.setId("gr1");
        row.setTdataid("td1");
        row.setGroupid("g4");
        row.setDatajson(dataJson);
        return row;
    }

    private PerfTdata tdata() {
        PerfTdata set = new PerfTdata();
        set.setId("td1");
        set.setProjectid("p1");
        set.setState("1");
        set.setPersonjson("{\"persons\":[{\"objkey\":\"u1\",\"coef\":1}]}");
        return set;
    }

    @Test
    void sharedTicketsParsedAndBucketedByObjkey() {
        String dataJson = "{\"sharedTickets\":["
                + "{\"objkey\":\"u1\",\"groupId\":\"g4\",\"unitId\":\"NONE\",\"raterKey\":\"SHARED\","
                + "\"items\":[{\"gitemId\":\"gi1\",\"indkey\":\"i1\","
                + "\"rows\":[{\"dynId\":\"NONE\",\"values\":{\"qty\":10,\"grade\":\"a\"}}]}]}]}";
        TdataRuntimeDataProvider provider =
                new TdataRuntimeDataProvider(tdata(), List.of(groupRow(dataJson)));

        List<RawTicket> tickets = provider.sharedVotesOf("u1");
        assertEquals(1, tickets.size());
        RawTicket t = tickets.get(0);
        assertEquals("g4", t.getGroupId());
        assertEquals("NONE", t.getUnitId());
        assertEquals("SHARED", t.getRaterKey());
        RawTicket.RawItem item = t.getItems().get(0);
        assertEquals("gi1", item.getGitemId());
        assertEquals("i1", item.getIndkey());
        RawTicket.RawRow row = item.getRows().get(0);
        assertEquals("NONE", row.getDynId());
        //数字保持 BigDecimal、选项保持字符串（与老票 parseItems 同口径）
        assertEquals(0, new BigDecimal("10").compareTo((BigDecimal) row.getValues().get("qty")));
        assertEquals("a", row.getValues().get("grade"));
    }

    @Test
    void missingKeyAndUnknownObjkeyYieldEmptyList() {
        //无 sharedTickets 键（老数据/黄金夹具空列表契约）：返空列表不返 null
        TdataRuntimeDataProvider empty =
                new TdataRuntimeDataProvider(tdata(), List.of(groupRow("{\"tickets\":[]}")));
        assertTrue(empty.sharedVotesOf("u1").isEmpty());
        assertTrue(empty.sharedVotesOf("nobody").isEmpty());
    }
}
