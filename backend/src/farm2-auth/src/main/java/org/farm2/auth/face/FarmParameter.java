package org.farm2.auth.face;

import lombok.extern.slf4j.Slf4j;
import org.farm2.auth.domain.Parameter;
import org.farm2.auth.service.ParameterServiceInter;
import org.farm2.auth.service.RoleParaServiceInter;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.event.inter.Farm2EventHandle;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.base.parameter.ParameterDomain;
import org.farm2.base.parameter.ParameterGroupDomain;
import org.farm2.base.parameter.impl.FarmParameterByXml;
import org.farm2.base.web.Farm2BeanFactory;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.caches.handle.FarmCachesCreator;
import org.farm2.tools.files.Farm2FileUtils;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.io.File;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
public class FarmParameter implements FarmParameterInter {
    @Autowired
    private ParameterServiceInter parameterServiceImpl;
    @Autowired
    private RoleParaServiceInter roleParaServiceImpl;
    private FarmParameterByXml xmlConfig = new FarmParameterByXml();

    public static FarmParameterInter getInstance() {
        try {
            return (FarmParameterInter) Farm2BeanFactory.getBean(FarmParameter.class);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Spring Bean 初始化入口：在 {@code @PostConstruct} 阶段就把 XML 参数同步进 DB，
     * 并把 {@code AUTO} 占位符替换为真实目录路径。
     *
     * <p>背景：{@code LuceneSearchEngineManager} 等检索后端 Bean 在 Spring 启动期就需要读
     * 索引目录参数，而本类原先的 {@link #initXmlToDatabase()} / {@link #initDefaultPaths()}
     * 是在 {@code ApplicationRunner.run()}（{@code InitTask}）里才执行的——晚于 Bean 创建期，
     * 导致首次启动（DB 为空）或参数表未就绪时 Bean 构造 NPE。
     *
     * <p>Spring 依赖图保证：本方法在本 Bean 依赖注入完成后立即执行，而依赖本 Bean 的 Bean
     * （如 {@code LuceneSearchEngineManager}）必须等本 Bean 创建完成才创建，因此调参时参数表
     * 一定就绪。{@code InitTask} 中的同名调用保留为幂等兜底。
     */
    @PostConstruct
    public void initAtBeanReady() {
        // 1. XML 同步到 DB（首次启动插入全量；后续启动幂等）
        initXmlToDatabase();
        // 2. AUTO 替换为真实目录路径（首次启动后写盘；后续启动 no-op）
        initDefaultPaths();
        // 注意：vtype=8 图片参数的附件认领兜底（registAllImageParamFiles）不能放在这里——
        // 本阶段 Farm2BeanFactory.appContext 尚未赋值（InitTask.run 才 set），只能由 InitTask 调用
    }

    @Override
    public String getStringParameter(String key) {
        Parameter param = FarmCaches.getInstance().getCacheData(key, FarmCacheKeys.PARAMETER, new FarmCachesCreator() {
            @Override
            public Object handle(String key) {
                return parameterServiceImpl.getParameterByKey(key);
            }
        });
        String value = null;
        if (param != null) {
            value = param.getPvalue();
        }
        if (value == null) {
            value = xmlConfig.getValMap().get(key);
        }
        if (param != null && FarmUserContextLoader.isLogin() && param.getUserable().equals("1")) {
            //2.加载角色参数
            String roleVal = roleParaServiceImpl.getParameterByKey(key, FarmUserContextLoader.getCurrentUser(), true);
            if (roleVal != null) {
                value = roleVal;
            }
        }
        return value;
    }

    @Override
    public void initXmlToDatabase() {
        xmlConfig.readConfigFromXml("farm2config");
        //1XML，2自定义,3过期XML
        //必须按 PKEY 全量建索引（不能只取 sourcetype=1）：同一 key 被标过期(3)后又加回 XML 时，
        //只查 1 会误判为“不存在”而再插一条，findByKey（selectOne）从此永远报“found: 2”
        List<Parameter> dbParas = parameterServiceImpl.getAllParameters();
        Map<String, Parameter> dicMap = new HashMap<>();
        for (Parameter node : dbParas) {
            if (node.getPkey() == null) {
                continue;
            }
            Parameter exist = dicMap.get(node.getPkey());
            if (exist != null) {
                //历史脏数据：同 key 多条。保留一条（XML 源优先，其次更新时间新的），其余物理删除
                Parameter keep = pickKeepParameter(exist, node);
                Parameter drop = keep == exist ? node : exist;
                log.warn("[参数同步] 检测到重复参数 PKEY={}，保留 ID={}，删除 ID={}",
                        node.getPkey(), keep.getId(), drop.getId());
                parameterServiceImpl.purgeParameter(drop.getId());
                dicMap.put(node.getPkey(), keep);
                continue;
            }
            dicMap.put(node.getPkey(), node);
            //过期参数就标注（已标记过的不再重复写库）
            if (!xmlConfig.getValMap().containsKey(node.getPkey()) && !"3".equals(node.getSourcetype())) {
                parameterServiceImpl.editSourceType(node.getId(), "3");
            }
        }
        for (ParameterDomain node : xmlConfig.getParas()) {
            Parameter dbParam = dicMap.get(node.getParameterKey());
            if (dbParam != null) {
                //有参数就修改
                dbParam.setSourcetype("1");
                dbParam.setVtype("1");
                {
                    if (node.getParameterType().equals("boolean")) {
                        dbParam.setVtype("2");
                    }
                    if (node.getParameterType().equals("number")) {
                        dbParam.setVtype("3");
                    }
                    if (node.getParameterType().equals("text")) {
                        dbParam.setVtype("4");
                    }
                    if (node.getParameterType().equals("enum")) {
                        dbParam.setVtype("5");
                    }
                    if (node.getParameterType().equals("filesize")) {
                        dbParam.setVtype("6");
                    }
                    if (node.getParameterType().equals("list")) {
                        dbParam.setVtype("7");
                    }
                    if (node.getParameterType().equals("image")) {
                        dbParam.setVtype("8");
                    }
                }
                dbParam.setPkey(node.getParameterKey());
                dbParam.setUserable(node.isUserAble() ? "1" : "0");
                dbParam.setDescribes(node.getParameterDescribe());
                //dbParam.setPvalue(node.getParameterVal());
                dbParam.setName(node.getParameterName());
                dbParam.setGkey(node.getGroupKey());
                dbParam.setGname(node.getGroupName());
                dbParam.setVersion(node.getParameterVersion());
                parameterServiceImpl.editParameterEntity(dbParam);
            } else {
                //没有参数就插入
                dbParam = new Parameter();
                dbParam.setEuserkey(":SYSTEM");
                dbParam.setSourcetype("1");
                // vtype 映射：1文本 2布尔 3数值 4大文本 5枚举 6文件大小 7列表 8图片（默认文本）
                String insertVtype = "1";
                if (node.getParameterType().equals("boolean")) {
                    insertVtype = "2";
                } else if (node.getParameterType().equals("number")) {
                    insertVtype = "3";
                } else if (node.getParameterType().equals("text")) {
                    insertVtype = "4";
                } else if (node.getParameterType().equals("enum")) {
                    insertVtype = "5";
                } else if (node.getParameterType().equals("filesize")) {
                    insertVtype = "6";
                } else if (node.getParameterType().equals("list")) {
                    insertVtype = "7";
                } else if (node.getParameterType().equals("image")) {
                    insertVtype = "8";
                }
                dbParam.setVtype(insertVtype);
                dbParam.setPkey(node.getParameterKey());
                dbParam.setUserable(node.isUserAble() ? "1" : "0");
                dbParam.setDescribes(node.getParameterDescribe());
                dbParam.setPvalue(node.getParameterVal());
                dbParam.setName(node.getParameterName());
                dbParam.setGkey(node.getGroupKey());
                dbParam.setGname(node.getGroupName());
                dbParam.setVersion(node.getParameterVersion());
                parameterServiceImpl.insertParameterEntity(dbParam);
            }
        }
        log.info(I18n.msg("加载XML配置参数?条", xmlConfig.getParas().size()));
    }

    /**
     * 同一 PKEY 多条时选保留项：XML 源（sourcetype=1）优先，其次更新时间新的
     *
     * @param a 已有记录
     * @param b 新记录
     * @return 保留的记录
     */
    private Parameter pickKeepParameter(Parameter a, Parameter b) {
        boolean aXml = "1".equals(a.getSourcetype());
        boolean bXml = "1".equals(b.getSourcetype());
        if (aXml != bXml) {
            return aXml ? a : b;
        }
        String aTime = a.getEtime() == null ? "" : a.getEtime();
        String bTime = b.getEtime() == null ? "" : b.getEtime();
        return aTime.compareTo(bTime) >= 0 ? a : b;
    }

    @Override
    public List<Map<String, String>> getParameterOptions(String key) {
        if (key == null) {
            return List.of();
        }
        // XML 在 @PostConstruct 阶段已由 initXmlToDatabase 解析，此处直接读内存
        return xmlConfig.getOptionsMap().getOrDefault(key, List.of());
    }

    @Override
    public List<ParameterGroupDomain> getGroups() {
        List<Parameter> dbParas = parameterServiceImpl.getParametersBySourcetype("1");
        List<ParameterGroupDomain> groups = new ArrayList<>();
        Set<String> groupKey = new HashSet<>();
        for (Parameter param : dbParas) {
            if (!groupKey.contains(param.getGkey())) {
                groupKey.add(param.getGkey());
                groups.add(new ParameterGroupDomain(param.getGname(), param.getGkey()));
            }
        }
        groups.sort(new Comparator<ParameterGroupDomain>() {
            @Override
            public int compare(ParameterGroupDomain o1, ParameterGroupDomain o2) {
                return o1.getKey().compareTo(o2.getKey());
            }
        });
        return groups;
    }

    @Override
    public int getIntParameter(String key) {
        return Integer.valueOf(getStringParameter(key));
    }

    @Override
    public List<String> getStringListParameter(String key) {
        String value = getStringParameter(key);
        if (value == null || value.trim().isEmpty()) {
            return List.of(); // 如果值为空或仅包含空白字符，则返回空列表
        }
        List<String> list = Arrays.stream(value.split(",")).map(String::trim) // 去除每个字符串两边的空格
                .collect(Collectors.toList()); // 收集结果到一个列表
        return list;
    }

    @Override
    public Long getLongParameter(String key) {
        // 参数不存在或为空时返回 null（包装类型本义），由调用方走默认值分支；
        // 此前 Long.valueOf(null) 直接抛 NumberFormatException，使调用方的 null 防御失效
        String value = getStringParameter(key);
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return Long.valueOf(value.trim());
    }

    @Override
    public boolean getBooleanParameter(String key) {
        return Boolean.valueOf(getStringParameter(key));
    }

    @Override
    public Object getObjectParameter(String key) {
        String type = xmlConfig.getTypeMap().get(key);
        String val = getStringParameter(key);
        //boolean|string|number|filesize；filesize 按数值(字节)返回，前端上传校验直接比较
        if ("boolean".equals(type)) {
            return Boolean.valueOf(val);
        }
        if ("number".equals(type) || "filesize".equals(type)) {
            return Long.valueOf(val);
        }
        return val;
    }

    /**
     * 获取参数的scope属性
     *
     * @param key 参数key
     * @return scope值，如 "frontend"，如果没有设置则返回 null
     */
    public String getParameterScope(String key) {
        return xmlConfig.getScopeMap().get(key);
    }

    /**
     * 获取所有指定scope的参数key列表
     *
     * @param scope scope值，如 "frontend"
     * @return 匹配scope的参数key列表
     */
    public List<String> getParameterKeysByScope(String scope) {
        if (scope == null || scope.isEmpty()) {
            return List.of();
        }
        return xmlConfig.getScopeMap().entrySet().stream()
                .filter(entry -> scope.equals(entry.getValue()))
                .map(Map.Entry::getKey)
                .collect(Collectors.toList());
    }

    public void initDefaultPaths() {
        //附件存放目录
        initParasFilePath("farm2.config.file.dir", "files");
        //附件扩展目录
        initParasFilePath("farm2.config.file.ex.dir", "wdap");
        //导出文件临时目录
        initParasFilePath("farm2.config.file.export.dir", "export");
        //rag索引存放目录
        initParasFilePath("farm2.config.lucene.rag.dir", "ragIndex");
        //索引文件存放目录
        initParasFilePath("farm2.config.lucene.index.dir", "index");
        //绩效周期归档目录：允许空白启动初始化，其他既有目录参数行为不变
        initParasFilePath("farm2.config.perf.cycle.archive.dir", "perfArchive", true);
    }

    private void initParasFilePath(String key, String dirPathName) {
        initParasFilePath(key, dirPathName, false);
    }

    /** blankToAuto=true 时，空白参数也按 AUTO 初始化；仅用于新增的绩效归档目录。 */
    private void initParasFilePath(String key, String dirPathName, boolean blankToAuto) {
        String path = getStringParameter(key);
        if (blankToAuto && (path == null || path.isBlank())) {
            path = "AUTO";
        }
        if (hasAutoDirectory(path)) {
            //仅替换完整 AUTO 目录段，不能把 D:/AUTO-BACKUP 等用户自定义路径误判为占位符。
            try {
                File defaultFile = Farm2FileUtils.getDefaultFileBasePath(dirPathName);
                defaultFile.mkdirs();
                path = replaceAutoDirectory(path, defaultFile.getPath());
                parameterServiceImpl.editParameterVal(key, path, null);
                log.info("init dir path:" + path);
            } catch (Exception e) {
                log.error("初始化参数目录失败", e);
            }
        }
    }

    private boolean hasAutoDirectory(String path) {
        if (path == null) return false;
        for (String group : path.split(",")) {
            if (directoryPart(group).trim().equals("AUTO")) return true;
        }
        return false;
    }

    private String replaceAutoDirectory(String path, String defaultPath) {
        List<String> groups = new ArrayList<>();
        for (String group : path.split(",")) {
            int colon = group.indexOf(':');
            String prefix = colon >= 0 ? group.substring(0, colon + 1) : "";
            groups.add(directoryPart(group).trim().equals("AUTO") ? prefix + defaultPath : group);
        }
        return String.join(",", groups);
    }

    private String directoryPart(String group) {
        int colon = group.indexOf(':');
        return colon >= 0 ? group.substring(colon + 1) : group;
    }
}
