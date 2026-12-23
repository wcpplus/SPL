package org.farm2.flow;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.farm2.auth.dao.UserRoleDao;
import org.farm2.auth.service.DicEntityServiceInter;
import org.farm2.auth.service.DicTypeServiceInter;
import org.farm2.base.parameter.FarmParameterInter;
import org.farm2.luser.dao.LocalUserDao;
import org.farm2.luser.service.LocalUserServiceInter;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.flow.dao.FlowAiSnapshotDao;
import org.farm2.flow.dao.FlowBiztypeDao;
import org.farm2.flow.dao.FlowBranchDao;
import org.farm2.flow.dao.FlowCategoryDao;
import org.farm2.flow.dao.FlowDefineDao;
import org.farm2.flow.dao.FlowInstanceDao;
import org.farm2.flow.dao.FlowMiBatchDao;
import org.farm2.flow.dao.FlowNodeDao;
import org.farm2.flow.dao.FlowRecordDao;
import org.farm2.flow.dao.FlowSegmentJobDao;
import org.farm2.flow.dao.FlowTaskDao;
import org.farm2.flow.dao.FlowTaskWarnDao;
import org.farm2.flow.dao.FlowTimerDao;
import org.farm2.flow.dao.FlowVariableDao;
import org.farm2.flow.dao.FlowVersionDao;
import org.farm2.flow.engine.FlowEngine;
import org.farm2.flow.service.impl.FlowDefineServiceImpl;
import org.farm2.flow.service.impl.FlowInlineFormServiceImpl;
import org.farm2.form.service.FormCategoryServiceInter;
import org.farm2.form.service.FormDefineServiceInter;
import org.farm2.form.service.FormVersionServiceInter;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.ClassPathBeanDefinitionScanner;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Repository;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;

/**
 * farm2-flow Spring 装配冒烟测试：真实组件扫描 + 上下文 refresh，
 * Bean 循环依赖 / 装配缺失在测试期即红（v0.10.0 期间两度只在应用启动时才暴露：
 * a1d756b Bean 循环、@Lazy 断环）。
 *
 * <p>不引入 @SpringBootTest、不连数据库：Dao（继承 SuperDao，需数据源）与
 * 跨模块必填依赖以 Mockito mock 作为单例预注册；线程池配置（FlowExecutorConfig）
 * 与全部引擎/服务组件为真实装配。
 *
 * @author SPL
 */
class FlowContextSmokeTest {

    @Test
    void wholeModuleContextWires() {
        try (AnnotationConfigApplicationContext context =
                     new AnnotationConfigApplicationContext()) {
            ClassPathBeanDefinitionScanner scanner =
                    new ClassPathBeanDefinitionScanner(context);
            //Dao 需数据库不参与装配（下面 mock 注册）
            scanner.addExcludeFilter(new AnnotationTypeFilter(Repository.class));
            scanner.scan("org.farm2.flow");

            registerMocks(context);
            context.refresh();

            //关键组件就位：循环依赖/构造参数缺失会在 refresh 阶段直接失败
            assertNotNull(context.getBean(FlowEngine.class));
            assertNotNull(context.getBean(FlowDefineServiceImpl.class));
            assertNotNull(context.getBean(FlowInlineFormServiceImpl.class));
            //@Configuration 线程池真实生效
            assertNotNull(context.getBean("flowSegmentExecutor"));
        }
    }

    /** 预注册 mock 单例：flow Dao + 跨模块必填依赖 + ObjectMapper */
    private static void registerMocks(AnnotationConfigApplicationContext context) {
        Class<?>[] mockTypes = {
                //flow 自身 Dao（15）
                FlowAiSnapshotDao.class, FlowBiztypeDao.class, FlowBranchDao.class, FlowCategoryDao.class,
                FlowRecordDao.class, FlowDefineDao.class, FlowTaskDao.class,
                FlowVariableDao.class, FlowVersionDao.class, FlowTimerDao.class,
                FlowSegmentJobDao.class, FlowNodeDao.class, FlowInstanceDao.class,
                FlowMiBatchDao.class, FlowTaskWarnDao.class,
                //跨模块依赖
                LocalUserDao.class, LocalUserServiceInter.class, UserRoleDao.class,
                org.farm2.luser.dao.LocalOrgDao.class,
                DicEntityServiceInter.class, DicTypeServiceInter.class,
                FarmParameterInter.class, ResourceFileServiceInter.class,
                FormCategoryServiceInter.class,
                FormDefineServiceInter.class, FormVersionServiceInter.class};
        for (Class<?> type : mockTypes) {
            String simple = type.getSimpleName();
            String name = Character.toLowerCase(simple.charAt(0)) + simple.substring(1);
            context.getBeanFactory().registerSingleton(name, mock(type));
        }
        context.getBeanFactory().registerSingleton("objectMapper", new ObjectMapper());
    }
}
