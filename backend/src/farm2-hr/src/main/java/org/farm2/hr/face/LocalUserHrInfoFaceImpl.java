package org.farm2.hr.face;

import org.farm2.hr.service.HrEmpPositionServiceInter;
import org.farm2.hr.service.HrEmpStatusClassifier;
import org.farm2.luser.face.LocalUserHrInfoFace;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 用户列表 HR 信息富化实现。
 * <p>
 * 任职状态口径委托 {@link HrEmpStatusClassifier} 单点推导（与员工管理共用，禁止再写一份状态分类）；
 * 岗位名仍按当前页批量取（getCurrentMainsInfo 内含维度名解析，仅服务页内行）。
 * 行内补：POSITIONNAME/EMPSTATUS（中文名，兼容既有用户选择器）/STATUSCODE/STATUSINFERRED/ENTRYDATE。
 *
 * @author SPL
 */
@Component
public class LocalUserHrInfoFaceImpl implements LocalUserHrInfoFace {

    private final HrEmpPositionServiceInter hrEmpPositionService;
    private final HrEmpStatusClassifier hrEmpStatusClassifier;

    public LocalUserHrInfoFaceImpl(HrEmpPositionServiceInter hrEmpPositionService,
                                   HrEmpStatusClassifier hrEmpStatusClassifier) {
        this.hrEmpPositionService = hrEmpPositionService;
        this.hrEmpStatusClassifier = hrEmpStatusClassifier;
    }

    @Override
    public void enrichUserRows(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        List<String> userkeys = rows.stream()
                .map(r -> String.valueOf(r.get("LOGINNAME")))
                .filter(k -> k != null && !"null".equals(k) && !k.isBlank())
                .toList();
        if (userkeys.isEmpty()) {
            return;
        }
        //当前主岗信息（仅当前页；无主岗员工不在 map 中）——整行保留，岗位/序列/职级/职务一次补齐，
        //消费方（用户管理列表）无需再二次调 currentmains
        Map<String, Map<String, Object>> mainsMap = new HashMap<>();
        for (Map<String, Object> m : hrEmpPositionService.getCurrentMainsInfo(userkeys)) {
            Object userkey = m.get("USERKEY");
            if (userkey != null) {
                mainsMap.put(String.valueOf(userkey), m);
            }
        }
        //任职状态/入职日：全员单点分类快照（含"无事件有主岗=正式推定"）
        HrEmpStatusClassifier.Snapshot snapshot = hrEmpStatusClassifier.load();
        Map<String, String> statusCodes = snapshot.statusCodes();
        for (Map<String, Object> row : rows) {
            String key = String.valueOf(row.get("LOGINNAME"));
            Map<String, Object> main = mainsMap.get(key);
            String pos = main == null ? null : String.valueOf(main.get("POSITIONNAME"));
            row.put("POSITIONNAME", pos == null ? "—"
                    : (pos.isBlank() || "无".equals(pos) ? "—" : pos));
            row.put("POSITIONID", main == null ? null : main.get("POSITIONID"));
            row.put("SERIESNAME", main == null || main.get("SERIESNAME") == null
                    ? "" : String.valueOf(main.get("SERIESNAME")));
            row.put("LEVELNAME", main == null || main.get("LEVELNAME") == null
                    ? "" : String.valueOf(main.get("LEVELNAME")));
            row.put("DUTYNAME", main == null || main.get("DUTYNAME") == null
                    ? "" : String.valueOf(main.get("DUTYNAME")));
            String code = statusCodes.get(key);
            boolean inferred = snapshot.inferredKeys().contains(key);
            row.put("STATUSCODE", code);
            row.put("STATUSINFERRED", inferred);
            //中文名保持旧出口（用户选择器直接展示）；推定人员状态码 2，文本给"正式"
            row.put("EMPSTATUS", code == null ? "" : statusName(code));
            row.put("ENTRYDATE", snapshot.entryDates().get(key));
        }
    }

    /** 状态码：1试用、2正式、3离职、4退休（"在职"为集合概念=试用+正式，见 HrEmpStatusClassifier） */
    private String statusName(String code) {
        return switch (code) {
            case "1" -> "试用";
            case "2" -> "正式";
            case "3" -> "离职";
            case "4" -> "退休";
            default -> "";
        };
    }
}
