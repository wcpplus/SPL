package org.farm2.service.controller.api;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import jakarta.servlet.http.HttpServletRequest;
import org.farm2.luser.domain.LocalUser;
import org.farm2.perf.dao.PerfEunitDao;
import org.farm2.perf.dao.PerfGroupDao;
import org.farm2.perf.dao.PerfGroupRefprojectDao;
import org.farm2.perf.dao.PerfGitemDao;
import org.farm2.perf.dao.PerfIndicatorDao;
import org.farm2.perf.dao.PerfItypeDao;
import org.farm2.perf.dao.PerfIvalueDao;
import org.farm2.perf.dao.PerfProjectDao;
import org.farm2.perf.dao.PerfPtypeDao;
import org.farm2.perf.dao.PerfRaterGroupDao;
import org.farm2.perf.dao.PerfRruleDao;
import org.farm2.perf.dao.PerfTargetDao;
import org.farm2.perf.dao.PerfTdataDao;
import org.farm2.perf.dao.PerfTdataGroupDao;
import org.farm2.perf.dto.api.ApiPerfPackageValidateResponse;
import org.farm2.perf.service.impl.PerfPackageImportService;
import org.farm2.perf.utils.PerfPackageErrorCode;
import org.farm2.perf.utils.PerfPackageGuideDocument;
import org.farm2.service.utils.FarmSkcApiUtils;
import org.farm2.tools.web.FarmResponseResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * 方案包开放校验接口全链路集成测试：控制器不 mock 校验链，
 * 直连真实 PerfPackageImportService（版本闸/零 ID 闸/结构自洽/指纹/冲突探测全跑），
 * DAO 仅以空库桩承接。输入样例直接抽取自随包下发的 AI 说明书，
 * 保证「文档教 AI 写的包」经开放接口真实可过。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WebApiV1PerfPackageIntegrationTest {

    @Mock private PerfProjectDao perfProjectDao;
    @Mock private PerfPtypeDao perfPtypeDao;
    @Mock private PerfGroupDao perfGroupDao;
    @Mock private PerfRaterGroupDao perfRaterGroupDao;
    @Mock private PerfGitemDao perfGitemDao;
    @Mock private PerfEunitDao perfEunitDao;
    @Mock private PerfGroupRefprojectDao perfGroupRefprojectDao;
    @Mock private PerfRruleDao perfRruleDao;
    @Mock private PerfIndicatorDao perfIndicatorDao;
    @Mock private PerfIvalueDao perfIvalueDao;
    @Mock private PerfItypeDao perfItypeDao;
    @Mock private PerfTargetDao perfTargetDao;
    @Mock private PerfTdataDao perfTdataDao;
    @Mock private PerfTdataGroupDao perfTdataGroupDao;
    @Mock private org.farm2.files.utils.FileDownloadUtils fileDownloadUtils;
    @Mock private HttpServletRequest request;

    private WebApiV1PerfPackageController controller;

    @BeforeEach
    void setUp() {
        //空库桩：无项目冲突、无指标复用、无分类/目标树——preview 只读路径只碰这四类查询
        when(perfProjectDao.findByProkey(org.mockito.ArgumentMatchers.any())).thenReturn(null);
        when(perfIndicatorDao.findByIndkey(org.mockito.ArgumentMatchers.any())).thenReturn(null);
        when(perfItypeDao.findAllEnabled()).thenReturn(List.of());
        when(perfTargetDao.findAllForMap()).thenReturn(List.of());
        PerfPackageImportService realService = new PerfPackageImportService(
                perfProjectDao, perfPtypeDao, perfGroupDao, perfRaterGroupDao, perfGitemDao,
                perfEunitDao, perfGroupRefprojectDao, perfRruleDao, perfIndicatorDao, perfIvalueDao,
                perfItypeDao, perfTargetDao, perfTdataDao, perfTdataGroupDao);
        controller = new WebApiV1PerfPackageController(realService, fileDownloadUtils,
                new com.fasterxml.jackson.databind.ObjectMapper());
    }

    private FarmResponseResult callValidate(String rawJson) {
        try (MockedStatic<FarmSkcApiUtils> skc = mockStatic(FarmSkcApiUtils.class)) {
            LocalUser apiUser = new LocalUser();
            apiUser.setLoginname("api001");
            skc.when(() -> FarmSkcApiUtils.getApiUser(request)).thenReturn(apiUser);
            return controller.validate(rawJson, request);
        }
    }

    /** 抽取说明书第 7 节完整 JSON 样例（与 PerfPackageGuideDocumentTest 同口径） */
    private JSONObject guideSample() {
        String text = PerfPackageGuideDocument.loadUtf8();
        for (String block : text.split("```")) {
            String trimmed = block.strip();
            if (trimmed.startsWith("json") && trimmed.contains("\"formatVersion\": 1")) {
                return JSON.parseObject(trimmed.substring("json".length()).strip());
            }
        }
        throw new AssertionError("说明书中未找到完整 JSON 样例块");
    }

    @Test
    void guideSample_passesRealValidationChain_asImportable() {
        FarmResponseResult resp = callValidate(JSON.toJSONString(guideSample()));

        assertEquals(1, resp.getCode());
        ApiPerfPackageValidateResponse data =
                assertInstanceOf(ApiPerfPackageValidateResponse.class, resp.getData());
        assertTrue(data.isCanImport(), "说明书样例应通过完整校验链，实际 errors=" + data.getErrors());
        assertTrue(data.getErrorCodes().isEmpty(), "可导入包不应有机器码");
        assertEquals(1, data.getFormatVersion());
        assertEquals("pro_demo_ai", data.getSourceProkey());
        assertEquals(2, data.getSummary().getGroups());
        assertEquals(2, data.getSummary().getUnits());
        assertEquals(1, data.getSummary().getGitems());
        assertEquals(1, data.getSummary().getIndicatorsNew());
        assertEquals(1, data.getSummary().getRaterGroups());
    }

    @Test
    void danglingGrpkey_reportedByRealStructureValidator() {
        JSONObject pkg = guideSample();
        //把唯一挂接的所属组改成包内不存在的 grpkey
        pkg.getJSONArray("gitems").getJSONObject(0).put("grpkey", "g999");

        ApiPerfPackageValidateResponse data = callAndUnwrap(JSON.toJSONString(pkg));

        assertFalse(data.isCanImport());
        assertTrue(data.getErrors().stream().anyMatch(e -> e.contains("g999") && e.contains("grpkey")),
                "应点名悬空 grpkey，实际 errors=" + data.getErrors());
        assertCodesAlign(data, PerfPackageErrorCode.PKG_GRPKEY_DANGLING);
    }

    @Test
    void unsupportedEvalType_rejectedWithRealMessage() {
        JSONObject pkg = guideSample();
        pkg.getJSONArray("units").getJSONObject(0).put("evaltype", "7");

        ApiPerfPackageValidateResponse data = callAndUnwrap(JSON.toJSONString(pkg));

        assertFalse(data.isCanImport());
        assertTrue(data.getErrors().stream().anyMatch(e -> e.contains("1/2/6")),
                "应报仅支持 1/2/6 型，实际 errors=" + data.getErrors());
        assertCodesAlign(data, PerfPackageErrorCode.PKG_EVALTYPE_UNSUPPORTED);
    }

    @Test
    void leakedHexId_blockedByZeroIdGate() {
        JSONObject pkg = guideSample();
        //32 位小写 hex 库内 ID 形态，零泄漏闸必须在结构校验前拦下
        pkg.getJSONArray("groups").getJSONObject(0).put("name", "a3f1c2d4e5b60718293a4b5c6d7e8f90");

        ApiPerfPackageValidateResponse data = callAndUnwrap(JSON.toJSONString(pkg));

        assertFalse(data.isCanImport());
        assertTrue(data.getErrors().stream().anyMatch(e -> e.contains("库内 ID")),
                "应报未翻译库内 ID，实际 errors=" + data.getErrors());
        assertCodesAlign(data, PerfPackageErrorCode.PKG_RAW_ID_LEAK);
    }

    @Test
    void blindDefectShape_enumAndOptionErrorsCaughtByPreviewChain() {
        //盲测真实病灶复刻：周期码越界 + 选项型误填长文本码且带 options（结构闸补强前 canImport=true 静默放过）
        JSONObject pkg = guideSample();
        pkg.getJSONObject("project").put("cycletype", "9");
        JSONObject valueSlot = pkg.getJSONArray("indicators").getJSONObject(0)
                .getJSONArray("values").getJSONObject(0);
        valueSlot.put("valuetype", "2");
        valueSlot.put("options", "[{\"value\":\"opt_abcd1234\",\"name\":\"优秀\"}]");

        ApiPerfPackageValidateResponse data = callAndUnwrap(JSON.toJSONString(pkg));

        assertFalse(data.isCanImport());
        assertTrue(data.getErrors().stream().anyMatch(e -> e.contains("cycletype")),
                "周期枚举越界必须点名，实际 errors=" + data.getErrors());
        assertTrue(data.getErrors().stream().anyMatch(e -> e.contains("非选项型值槽")),
                "非选项型带 options 必须点名，实际 errors=" + data.getErrors());
        assertCodesAlign(data, PerfPackageErrorCode.PKG_CYCLETYPE_INVALID,
                PerfPackageErrorCode.PKG_OPTIONS_NOT_ALLOWED);
    }

    @Test
    void illegalJson_reportedAsPackageErrorNotRequestFailure() {
        //坏 JSON 是方案包问题而非鉴权/传输问题：仍 code=1，结论在 errors[]
        FarmResponseResult resp = callValidate("{ not a json");

        assertEquals(1, resp.getCode());
        ApiPerfPackageValidateResponse data =
                assertInstanceOf(ApiPerfPackageValidateResponse.class, resp.getData());
        assertFalse(data.isCanImport());
        assertTrue(data.getErrors().stream().anyMatch(e -> e.contains("合法 JSON")));
        assertCodesAlign(data, PerfPackageErrorCode.PKG_JSON_MALFORMED);
    }

    @Test
    void prokeyConflict_flaggedWhenTargetLibraryHasSameProkey() {
        String prokey = "pro_demo_ai";
        org.farm2.perf.domain.PerfProject existing = new org.farm2.perf.domain.PerfProject();
        existing.setProkey(prokey);
        when(perfProjectDao.findByProkey(prokey)).thenReturn(existing);

        ApiPerfPackageValidateResponse data = callAndUnwrap(JSON.toJSONString(guideSample()));

        assertTrue(data.isProkeyConflict());
        assertFalse(data.isCanImport());
        assertTrue(data.getErrors().stream().anyMatch(e -> e.contains("已存在")));
        assertCodesAlign(data, PerfPackageErrorCode.PKG_PROKEY_CONFLICT);
    }

    /** 机器码与中文清单必须等长同序，且预期码全部出现（允许同包另有其他错误码） */
    private void assertCodesAlign(ApiPerfPackageValidateResponse data, PerfPackageErrorCode... expected) {
        assertEquals(data.getErrors().size(), data.getErrorCodes().size(),
                "errorCodes 必须与 errors 等长同序，errors=" + data.getErrors());
        for (PerfPackageErrorCode code : expected) {
            assertTrue(data.getErrorCodes().contains(code.name()),
                    "应出机器码 " + code + "，实际 " + data.getErrorCodes());
        }
    }

    private ApiPerfPackageValidateResponse callAndUnwrap(String rawJson) {
        FarmResponseResult resp = callValidate(rawJson);
        assertEquals(1, resp.getCode(), "坏包也应是调用成功 code=1");
        return assertInstanceOf(ApiPerfPackageValidateResponse.class, resp.getData());
    }
}
