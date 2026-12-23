package org.farm2.perf.service.impl;

import org.farm2.perf.domain.PerfTdataGroup;
import org.farm2.perf.engine.model.EngineInput;
import org.farm2.perf.engine.model.Scheme;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * F7-S2 试算完整性闸对共评组（4）的适配：sharedTickets 识别、缺值文案、齐套通过。
 */
class TdataCompletenessSharedTest {

    private Scheme.Group sharedLeaf() {
        Scheme.Group g = new Scheme.Group();
        g.setId("g4");
        g.setGrpkey("g4");
        g.setGrouptype("4");
        g.setName("同事共评");
        return g;
    }

    private EngineInput.Person person(String objkey) {
        EngineInput.Person p = new EngineInput.Person();
        p.setObjkey(objkey);
        return p;
    }

    private PerfTdataGroup groupRow(String dataJson) {
        PerfTdataGroup row = new PerfTdataGroup();
        row.setId("r1");
        row.setTdataid("t1");
        row.setGroupid("g4");
        row.setDatajson(dataJson);
        return row;
    }

    @Test
    void personHasLeafDataRecognizesSharedTickets() {
        String json = "{\"sharedTickets\":[{\"objkey\":\"u1\",\"items\":[]}]}";
        assertTrue(TdataCompleteness.personHasLeafData(json, "u1"));
        assertFalse(TdataCompleteness.personHasLeafData(json, "u2"));
        //老环评票口径不受影响
        assertFalse(TdataCompleteness.personHasLeafData(
                "{\"tickets\":[{\"objkey\":\"u1\"}]}", "u2"));
    }

    @Test
    void checkNamesSharedTicketWhenPersonMissing() {
        Map<String, PerfTdataGroup> rows = new LinkedHashMap<>();
        rows.put("g4", groupRow("{\"sharedTickets\":[{\"objkey\":\"u1\"}]}"));
        RuntimeException ex = assertThrows(RuntimeException.class, () ->
                TdataCompleteness.check(List.of(sharedLeaf()), rows,
                        List.of(person("u1"), person("u2"))));
        assertTrue(ex.getMessage().contains("共评票"), "缺值文案应点名共评票，实际:" + ex.getMessage());
        assertTrue(ex.getMessage().contains("u2"));
    }

    @Test
    void checkPassesWhenEveryPersonHasSharedTicket() {
        Map<String, PerfTdataGroup> rows = new LinkedHashMap<>();
        rows.put("g4", groupRow("{\"sharedTickets\":["
                + "{\"objkey\":\"u1\"},{\"objkey\":\"u2\"}]}"));
        assertDoesNotThrow(() -> TdataCompleteness.check(List.of(sharedLeaf()), rows,
                List.of(person("u1"), person("u2"))));
    }
}
