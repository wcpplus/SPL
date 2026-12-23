package org.farm2.llm.utils;


import com.farm2.llm.client.inter.Farm2ClientInter;
import org.farm2.llm.domainx.LlmRegistClient;
import org.farm2.llm.enums.LlmFuncKeyEnum;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 大模型客户端实现类管理工具
 */
public class LlmClientImplUtils {

    private static final List<LlmRegistClient> clients = new CopyOnWriteArrayList<>();

    public static synchronized void registImpl(LlmFuncKeyEnum funckey, String title, String note, Class clietnClass) {
        // 防重复注册（同类被多次初始化/重复登记时只保留一条）
        String className = clietnClass.getName();
        for (LlmRegistClient existing : clients) {
            if (existing.getClassName().equals(className)) {
                return;
            }
        }
        LlmRegistClient client = new LlmRegistClient();
        client.setNote(note);
        client.setTitle(title);
        client.setFuncKey(funckey.name() + ":" + funckey.getTitle());
        client.setClassName(className);
        client.setNeedParams(loadNeedParams(clietnClass));
        clients.add(client);
    }

    /**
     * 通过反射实例化客户端实现类，获得其需要配置的参数及默认值
     *
     * @param clietnClass 客户端实现类
     * @return 参数配置map；反射失败时返回null（前端按原逻辑展示全部参数）
     */
    private static Map<String, Farm2ClientInter.ParamConf> loadNeedParams(Class clietnClass) {
        try {
            Farm2ClientInter instance = (Farm2ClientInter) clietnClass.getDeclaredConstructor().newInstance();
            return instance.getNeedParams();
        } catch (Exception e) {
            return null;
        }
    }


    public static List<LlmRegistClient> getImpls() {
        return clients;
    }
}
