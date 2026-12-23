package org.farm2.perf.dao;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Mapper 注解 SQL 良构性回归网（F1b M3 启动事故后补）。
 *
 * <p>背景：&lt;script&gt; 注解按 XML 解析，裸 &lt;&gt; 等非法字符在 mock 单测里完全无感
 * （Mapper 被 mock，真实注解不解析），直到 Spring 启动期 MapperRegistry.addMapper 才 SAX 报错，
 * 直接导致整个应用起不来。本测试用纯 MyBatis {@link Configuration}（不连数据源、不起 Spring）
 * 复刻启动期的注解解析，把这类问题提前到单测阶段。
 *
 * <p>每个 Mapper 用独立 Configuration：不同 Mapper 继承 SuperMapper 带来同名语句 id（findById 等），
 * 同一 Configuration 会冲突，独立实例既隔离又能逐个定位出错接口。
 */
class MapperAnnotationValidityTest {

    @Test
    void allMapperAnnotationsAreWellFormed() throws ClassNotFoundException {
        List<String> mapperNames = scanMapperInterfaces();
        assertTrue(mapperNames.size() > 10, "应扫描到全部 Mapper 接口，实际：" + mapperNames.size());

        List<String> failures = new ArrayList<>();
        for (String className : mapperNames) {
            Class<?> mapperInterface = Class.forName(className);
            try {
                //addMapper 触发完整注解/script XML 解析，良构问题（SAXParseException 等）在此抛出
                new Configuration().addMapper(mapperInterface);
            } catch (RuntimeException e) {
                failures.add(className + " -> " + e.getMessage());
            }
        }
        assertTrue(failures.isEmpty(),
                "存在注解 SQL 良构性问题（检查 <script> 内是否写了裸 <>，应改 !=）：\n"
                        + String.join("\n", failures));
    }

    /** 扫描 dao 包下所有标注 @Mapper 的接口（含接口类型，默认 scanner 不收接口需覆写候选判定） */
    private List<String> scanMapperInterfaces() {
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false) {
                    @Override
                    protected boolean isCandidateComponent(AnnotatedBeanDefinition beanDefinition) {
                        return beanDefinition.getMetadata().isIndependent()
                                && beanDefinition.getMetadata().isInterface();
                    }
                };
        scanner.addIncludeFilter(new AnnotationTypeFilter(Mapper.class));
        List<String> names = new ArrayList<>();
        for (BeanDefinition bd : scanner.findCandidateComponents("org.farm2.perf.dao")) {
            names.add(bd.getBeanClassName());
        }
        // P6-3 分析子域独立成包，启动期同一套注解解析风险必须纳入本回归网。
        for (BeanDefinition bd : scanner.findCandidateComponents("org.farm2.perf.analysis.dao")) {
            names.add(bd.getBeanClassName());
        }
        return names;
    }
}
