package org.farm2.main;

import org.farm2.aiflow.app.events.EventChunkHandle;
import org.farm2.auth.events.EventLogHandle;
import org.farm2.auth.events.F2AuditLogWriter;
import org.farm2.auth.face.FarmParameter;
import org.farm2.auth.service.ParameterServiceInter;
import org.farm2.base.event.EventLane;
import org.farm2.base.event.face.F2AuditWriterFace;
import org.farm2.base.event.face.Farm2Events;
import org.farm2.base.event.inter.Farm2EventHandle;
import org.farm2.base.web.Farm2BeanFactory;
import org.farm2.luser.events.EventLoginHandle;
import org.farm2.service.event.*;
import org.farm2.skc.event.EventKnowHandle;
import org.farm2.skc.event.EventTypeHandle;
import org.farm2.tools.config.Farm2ConfigEnum;
import org.farm2.tools.config.Farm2ConfigUtils;
import org.farm2.wdap.event.EventWdapHandle;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Component
@Order(1)
public class InitTask implements ApplicationRunner {

    @Autowired
    private ApplicationContext applicationContext;

    @Override
    public void run(ApplicationArguments args) throws Exception {
        Farm2BeanFactory.setApplicationContext(applicationContext);
        //log.info(conf.toString());
        FarmParameter parameter = (FarmParameter) Farm2BeanFactory.getBean(FarmParameter.class);
        //将xml参数写入数据库
        parameter.initXmlToDatabase();
        //初始化配置参数中的附件默认地址
        parameter.initDefaultPaths();
        //vtype=8 图片参数附件认领兜底（认领功能上线前上传的历史图片仍是临时态，会被回收）；
        //必须在 Farm2BeanFactory.setApplicationContext 之后执行，故不能放在 FarmParameter 的 @PostConstruct 里
        ((ParameterServiceInter) Farm2BeanFactory.getBean(ParameterServiceInter.class)).registAllImageParamFiles();
        //登记审计同步写入器（AUDIT 级事件在业务事务内同步落审计表）
        Farm2Events.setAuditWriter((F2AuditWriterFace) Farm2BeanFactory.getBean(F2AuditLogWriter.class));
        //注册事件处理（按车道分组，车道间互不拖累）
        {
            //默认车道：知识相关附带处理
            Farm2Events.register((Farm2EventHandle) Farm2BeanFactory.getBean(EventKnowHandle.class), EventLane.DEFAULT);
            //索引车道：处理文本索引
            Farm2Events.register((Farm2EventHandle) Farm2BeanFactory.getBean(EventLuceneIndexHandle.class), EventLane.INDEX);
            //索引车道：处理RAG切片索引
            Farm2Events.register((Farm2EventHandle) Farm2BeanFactory.getBean(EventChunkHandle.class), EventLane.INDEX);
            //审计车道：记录日志
            Farm2Events.register((Farm2EventHandle) Farm2BeanFactory.getBean(EventLogHandle.class), EventLane.AUDIT);
            //审计车道：记录登录时间|写入授权
            Farm2Events.register((Farm2EventHandle) Farm2BeanFactory.getBean(EventLoginHandle.class), EventLane.AUDIT);
            //默认车道：生成预览文件
            Farm2Events.register((Farm2EventHandle) Farm2BeanFactory.getBean(EventWdapHandle.class), EventLane.DEFAULT);
            //默认车道：缓存刷新事件
            Farm2Events.register((Farm2EventHandle) Farm2BeanFactory.getBean(EventCacheClearHandle.class), EventLane.DEFAULT);
            //默认车道：分类相关事件
            Farm2Events.register((Farm2EventHandle) Farm2BeanFactory.getBean(EventTypeHandle.class), EventLane.DEFAULT);
            //通知车道：社交相关事件
            Farm2Events.register((Farm2EventHandle) Farm2BeanFactory.getBean(EventSocialHandle.class), EventLane.NOTIFY);
            //通知车道：发送通知
            Farm2Events.register((Farm2EventHandle) Farm2BeanFactory.getBean(EventSendMessagesHandle.class), EventLane.NOTIFY);
        }
        System.out.println("---------------------------------------------------------");
        System.out.println("----------------------STARTED----------------------------");
        System.out.println("---------------------------------------------------------");
        System.out.println(Farm2ConfigUtils.getInstance(Farm2ConfigEnum.FARM2_PROPERTIES).getData("farm2.config.app.name")+" "+Farm2ConfigUtils.getInstance(Farm2ConfigEnum.INFO_PROPERTIES).getData("farm2.conf.server.version"));
    }
}
