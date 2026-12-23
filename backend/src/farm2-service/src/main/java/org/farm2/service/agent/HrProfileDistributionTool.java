package org.farm2.service.agent;

import org.farm2.aiflow.app.agent.tool.AiAgentTool;
import org.farm2.aiflow.app.agent.tool.AiAgentToolContext;
import org.farm2.form.service.impl.FormFieldType;
import org.farm2.hr.dto.HrProfileDistItemDto;
import org.farm2.hr.service.HrEmpRosterServiceInter;
import org.farm2.hr.service.HrEmpStatusClassifier;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Agent 工具：在职员工档案维度分布（hr_profile_distribution）。
 *
 * <p>与门户 HR 驾驶舱性别/学历分布图同源：按档案模板中该内禀类型首个字段聚合在职人数，
 * 选项按定义顺序输出（含 0 计数项）+ 末尾"未填"桶；模板未配置该类型字段时如实告知。
 */
public class HrProfileDistributionTool implements AiAgentTool {

    /** 维度参数 → （字段类型, 中文名） */
    private static final Map<String, String[]> DIMENSIONS = Map.of(
            "gender", new String[]{FormFieldType.GENDER, "性别"},
            "education", new String[]{FormFieldType.EDUCATION, "学历"},
            "native_place", new String[]{FormFieldType.NATIVE_PLACE, "籍贯"});

    private final HrEmpStatusClassifier classifier;
    private final HrEmpRosterServiceInter rosterService;

    public HrProfileDistributionTool(HrEmpStatusClassifier classifier,
                                     HrEmpRosterServiceInter rosterService) {
        this.classifier = classifier;
        this.rosterService = rosterService;
    }

    @Override
    public String name() {
        return "hr_profile_distribution";
    }

    @Override
    public String displayName() {
        return "档案维度分布";
    }

    @Override
    public String description() {
        return "查询在职员工按档案维度的人数分布（性别/学历/籍贯）。"
                + "当用户询问男女比例、学历构成、籍贯分布时使用。"
                + "参数 dimension：gender=性别，education=学历，native_place=籍贯。"
                + "口径：统计范围=当前在职员工（试用+正式），按档案模板字段聚合，未填单独计数；"
                + "与门户HR驾驶舱分布图同源。";
    }

    @Override
    public String parametersJsonSchema() {
        return "{\"type\":\"object\",\"properties\":{"
                + "\"dimension\":{\"type\":\"string\",\"enum\":[\"gender\",\"education\",\"native_place\"],"
                + "\"description\":\"分布维度：gender=性别，education=学历，native_place=籍贯\"}"
                + "},\"required\":[\"dimension\"]}";
    }

    @Override
    public String visibleActionKey() {
        return HrAgentToolSupport.VISIBLE_PORTAL_HR;
    }

    @Override
    public String execute(String argsJson, AiAgentToolContext ctx) {
        String dimension = HrAgentToolSupport.argString(argsJson, "dimension");
        String[] mapping = dimension == null ? null : DIMENSIONS.get(dimension.toLowerCase());
        if (mapping == null) {
            return "参数 dimension 缺失或不支持（收到：" + (dimension == null ? "空" : dimension)
                    + "）。支持的维度：gender=性别，education=学历，native_place=籍贯。请指定其一重新查询。";
        }
        Set<String> activeSet = HrAgentToolSupport.activeSet(
                HrAgentToolSupport.loadSnapshot(ctx, classifier));
        List<HrProfileDistItemDto> items = rosterService.distByBuiltinField(mapping[0], activeSet);
        if (items == null) {
            return "员工档案模板中未配置「" + mapping[1] + "」字段，无法统计该维度分布。"
                    + "（如需此统计，请先在档案模板中添加对应类型的字段）";
        }
        return render(mapping[1], items, activeSet.size(), LocalDate.now());
    }

    static String render(String dimLabel, List<HrProfileDistItemDto> items, int activeTotal,
                         LocalDate date) {
        StringBuilder sb = new StringBuilder();
        sb.append("截至").append(HrAgentToolSupport.iso(date)).append("，在职员工")
                .append(dimLabel).append("分布：");
        for (int i = 0; i < items.size(); i++) {
            HrProfileDistItemDto item = items.get(i);
            if (i > 0) {
                sb.append("、");
            }
            sb.append(item.getLabel()).append(" ").append(item.getCount()).append(" 人");
        }
        sb.append("。（口径：统计范围=当前在职员工共 ").append(activeTotal)
                .append(" 人（试用+正式）；与门户HR驾驶舱").append(dimLabel).append("分布图同源）");
        return sb.toString();
    }
}
