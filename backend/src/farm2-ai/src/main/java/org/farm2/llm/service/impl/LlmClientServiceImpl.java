package org.farm2.llm.service.impl;

import com.farm2.llm.client.inter.Farm2ClientInter;
import com.farm2.llm.client.inter.Farm2EmbedClientInter;
import com.farm2.llm.client.inter.Farm2LlmClientInter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.farm2.auth.service.RoleServiceInter;
import org.farm2.base.db.FarmDbFields;
import org.farm2.base.domain.FarmRole;
import org.farm2.base.domain.FarmUserContext;
import org.farm2.base.domain.FarmUserContextLoader;
import org.farm2.base.exception.FarmExceptionUtils;
import org.farm2.llm.dao.LlmClientDao;
import org.farm2.llm.dao.LlmClientRoleDao;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.domain.LlmClientRole;
import org.farm2.llm.domainx.LlmAppKey;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.llm.service.LlmClientServiceInter;
import org.farm2.llm.utils.TestLog;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.caches.FarmCacheKeys;
import org.farm2.tools.caches.FarmCaches;
import org.farm2.tools.caches.handle.FarmCachesCreator;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.db.commons.DBRule;
import org.farm2.tools.db.commons.DBRuleList;
import org.farm2.tools.i18n.I18n;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 大模型接口
 *
 * @author cbtg自动生成  2025-2-13 22:00:30
 */
@Service
@Slf4j
public class LlmClientServiceImpl implements LlmClientServiceInter {
    @Autowired
    private LlmClientRoleDao llmClientRoleDao;

    @Autowired
    private LlmClientDao llmClientDao;
    @Autowired
    private RoleServiceInter roleServiceImpl;

    @Transactional
    @Override
    public LlmClient insertLlmClientEntity(LlmClient llmClient) {
        FarmDbFields.initInsertBean(llmClient, FarmUserContextLoader.getCurrentUser());

        if (llmClient.getFunckey().equals(LlmFuncKeyEnum.TALK.name())) {
            Farm2LlmClientInter client = null;
            try {
                client = (Farm2LlmClientInter) FarmBeanUtils.getInstance(llmClient.getImplclass());
            } catch (Exception e) {
                throw new RuntimeException("为发现对应接口类：" + llmClient.getImplclass());
            }
            llmClient.setName(client.getName());
        }
        if (llmClient.getFunckey().equals(LlmFuncKeyEnum.EMB.name())) {
            Farm2EmbedClientInter client = null;
            try {
                client = (Farm2EmbedClientInter) FarmBeanUtils.getInstance(llmClient.getImplclass());
            } catch (Exception e) {
                throw new RuntimeException("为发现对应接口类：" + llmClient.getImplclass());
            }
            llmClient.setName(client.getName());
        }
        FarmDbFields.initField(llmClient, "state", "0");
        FarmDbFields.initField(llmClient, "toolable", "0");//支持工具调用缺省否（DB 列 NOT NULL，直调 API 省略时兜底）
        FarmDbFields.initField(llmClient, "baseurl", "");
        FarmDbFields.initField(llmClient, "modelkey", "");
        FarmDbFields.initField(llmClient, "tokensize", "3500");
        //FarmBeanUtils.runFunctionByBlank(llmClient.getType(), "1", llmClient::setType);
        initAllAppkeys(llmClient);
        llmClientDao.insert(llmClient);
        //[tree：树形结构使用]
        //initTreeCode(actions.getId());
        return llmClient;
    }


    /**
     * 为模型客户端设置功能类型对应的全部指令类型
     *
     * @param llmClient
     */
    private void initAllAppkeys(LlmClient llmClient) {
        String funckey = llmClient.getFunckey();
        List<LlmAppKey> keys = LlmCommandModelEnum.getKeys();
        String appKeys = null;
        for (LlmAppKey key : keys) {
            if (key.getFunckey().name().equals(funckey)) {
                if (appKeys == null) {
                    appKeys = key.getKey();
                } else {
                    appKeys = appKeys + "," + key.getKey();
                }
            }
        }
        if (appKeys == null) {
            appKeys = "NONE";
        }
        llmClient.setAppkeys(appKeys);
    }


    @Transactional
    @Override
    public LlmClient editLlmClientEntity(LlmClient llmClient) {
        LlmClient saveLlmClient = getLlmClientById(llmClient.getId());
        FarmExceptionUtils.throwNullEx(saveLlmClient, I18n.msg("大模型接口不存在:?", llmClient.getId()));
        saveLlmClient.setId(llmClient.getId());
        saveLlmClient.setState(llmClient.getState());
        saveLlmClient.setNote(llmClient.getNote());
        saveLlmClient.setEtime(llmClient.getEtime());
        saveLlmClient.setName(llmClient.getName());
        saveLlmClient.setImplclass(llmClient.getImplclass());
        saveLlmClient.setApikey(llmClient.getApikey());
        saveLlmClient.setBaseurl(llmClient.getBaseurl());
        saveLlmClient.setModelkey(llmClient.getModelkey());
        saveLlmClient.setTokensize(llmClient.getTokensize());
        saveLlmClient.setProxyip(llmClient.getProxyip());
        saveLlmClient.setProxyport(llmClient.getProxyport());
        saveLlmClient.setDimensions(llmClient.getDimensions());
        saveLlmClient.setEnformat(llmClient.getEnformat());
        saveLlmClient.setThinkable(llmClient.getThinkable());
        saveLlmClient.setToolable(llmClient.getToolable());//支持工具调用（THINKABLE 同款漏字段静默丢弃前科，显式核对）
        saveLlmClient.setTitle(llmClient.getTitle());
        saveLlmClient.setAppkeys(llmClient.getAppkeys());
        saveLlmClient.setModellevel(llmClient.getModellevel());//自动选择优先级（列表页/modellevel接口与编辑表单共用此保存路径）
        FarmDbFields.initUpdateBean(saveLlmClient, FarmUserContextLoader.getCurrentUser());
        llmClientDao.update(saveLlmClient);
        return saveLlmClient;
    }

    @Transactional
    @Override
    public LlmClient getLlmClientById(String id) {
        return llmClientDao.findById(id);
    }

    @Transactional
    @Override
    public String copyLlmClient(String id) {
        LlmClient source = getLlmClientById(id);
        FarmExceptionUtils.throwNullEx(source, I18n.msg("大模型接口不存在:?", id));
        //1.复制接口主记录（副本默认禁用，避免与原接口同时参与客户端选举）
        LlmClient copy = FarmBeanUtils.copyProperties(source, new LlmClient());
        copy.setId(null);
        copy.setTitle(source.getTitle() + "-副本");
        copy.setState("0");
        FarmDbFields.initInsertBean(copy, FarmUserContextLoader.getCurrentUser());
        llmClientDao.insert(copy);
        //2.复制角色授权
        for (LlmClientRole role : llmClientRoleDao.find(DBRuleList.getInstance().add(new DBRule("CLIENTID", id, "=")).toList())) {
            LlmClientRole roleCopy = FarmBeanUtils.copyProperties(role, new LlmClientRole());
            roleCopy.setId(null);
            roleCopy.setClientid(copy.getId());
            llmClientRoleDao.insert(roleCopy);
        }
        return copy.getId();
    }

    @Override
    public List<LlmClient> getLlmClients(DataQuery query) {
        return llmClientDao.queryData(query.setCount(false)).getData(LlmClient.class);
    }

    @Override
    public LlmClient getAutoClient(LlmFuncKeyEnum funcKey, Boolean isCache) {
        return FarmCaches.getInstance().getCacheData(FarmCaches.getKey(funcKey.name()), FarmCacheKeys.LLM_AUTO_ABLE_CLIENT, new FarmCachesCreator() {
            @Override
            public Object handle(String key) {
                List<LlmClient> clients = getLlmClients(DataQuery.getInstance()
                        .addRule(new DBRule("STATE", "1", "="))
                        .addRule(new DBRule("FUNCKEY", funcKey, "=")));
                if (clients.isEmpty()) {
                    return null;
                }
                //按"自动选择优先级"(MODELLEVEL)取最高优先级的接口：数值越大越优先，空值视为0（最低）；
                //同优先级时保持数据库返回顺序（maxBy 遇到相等值保留先出现者，行为与改造前一致）
                return clients.stream()
                        .max(Comparator.comparingInt(c -> c.getModellevel() == null ? 0 : c.getModellevel()))
                        .orElse(null);
            }
        }, isCache);
    }

    @Override
    public LlmClient getAutoToolableClient(Boolean isCache) {
        // 缓存子键独立（"_TOOLABLE" 后缀），与 getAutoClient 的同区缓存互不污染；
        // 失效由 EventCacheClearHandle 按 LLM_AUTO_ABLE_CLIENT 区整区清理，天然覆盖本子键
        return FarmCaches.getInstance().getCacheData(
                FarmCaches.getKey(LlmFuncKeyEnum.TALK.name() + "_TOOLABLE"),
                FarmCacheKeys.LLM_AUTO_ABLE_CLIENT, new FarmCachesCreator() {
                    @Override
                    public Object handle(String key) {
                        List<LlmClient> clients = getLlmClients(DataQuery.getInstance()
                                .addRule(new DBRule("STATE", "1", "="))
                                .addRule(new DBRule("FUNCKEY", LlmFuncKeyEnum.TALK, "="))
                                .addRule(new DBRule("TOOLABLE", "1", "=")));
                        if (clients.isEmpty()) {
                            return null;
                        }
                        // 与 getAutoClient 同口径：MODELLEVEL 最高者优先，同级保持库返回序
                        return clients.stream()
                                .max(Comparator.comparingInt(c -> c.getModellevel() == null ? 0 : c.getModellevel()))
                                .orElse(null);
                    }
                }, isCache);
    }

    @Transactional
    @Override
    public DataResult searchLlmClient(DataQuery query) {
        DataResult result = llmClientDao.queryData(query);
        return result;
    }

    @Override
    public int getLlmClientNum(DataQuery query) {
        return llmClientDao.countData(query);
    }


    @Transactional
    @Override
    public void delLlmClient(String id) {
        /*[tree：树形结构使用]
        if ( llmClientDao.findByParentId(id).size() > 0) {
            throw new RuntimeException("不能删除该节点，请先删除其子节点");
        }
        */
        llmClientDao.deleteById(id);
    }

    @Override
    public int getNum(DataQuery query) {
        return llmClientDao.countData(query);
    }

    /**
     * 获得模型的实现类
     *
     * @param funcKey   //TALK("对话模型客户端"), EMB("向量模型客户端");
     * @param appkey    // SEARCH_ANALYSIS("智能检索"CREATE_ASSISTANT("创作助手"QUESTION_ANSWERING("知识问答" FORM_COMPLETION("表单完善
     * @param loginName //可空，登录名
     * @param testLogs  //可空，测试日志
     * @return
     */
    private Farm2ClientInter getClient(LlmFuncKeyEnum funcKey, LlmCommandModelEnum appkey, String loginName, TestLog testLogs) {
        List<FarmRole> userRoles = new ArrayList<>();
        /**
         * 当前用户和角色加载
         **/
        {
            if (StringUtils.isNotBlank(loginName)) {
                if (!loginName.equals("NONE")) {
                    userRoles = roleServiceImpl.getUserRoles(loginName, true);
                    TestLog.log(testLogs, "用户：" + loginName);
                } else {
                    TestLog.log(testLogs, "用户：无");
                }
            } else {
                FarmUserContext user = FarmUserContextLoader.getCurrentUser();
                if (user != null) {
                    userRoles = user.getRoles();
                    TestLog.log(testLogs, "用户：" + user.getLoginname());
                } else {
                    TestLog.log(testLogs, "用户：无");
                }
            }
            TestLog.log(testLogs, "用户角色：" + userRoles.stream().map((node) -> {
                return node.getName();
            }).collect(Collectors.joining(",")));
        }

        String appKeyFlag = appkey == null ? "ANY" : appkey.name();
        TestLog.log(testLogs, "指令TYPE：" + appKeyFlag);
        String cacheKey = FarmCaches.getKey(funcKey.name(), appKeyFlag, FarmUserContextLoader.getCurrentUserKey());
        Farm2ClientInter clientImpl = FarmCaches.getInstance().getCacheData(cacheKey, FarmCacheKeys.LLM_CLIENT);
        if (clientImpl == null || testLogs != null) {
            List<LlmClient> allClients = null;
            /**
             * 当前用户和角色有效的全部客户端
             **/
            {
                List<String> userRolekeys = userRoles.stream().map((node) -> {
                    return node.getKey();
                }).toList();
                allClients = llmClientDao.find(DBRuleList.getInstance().add(new DBRule("STATE", "1", "=")).add(new DBRule("FUNCKEY", funcKey.name(), "=")).toList()).stream().filter((node) -> {
                    List<String> clientPostkeys = llmClientRoleDao.find(DBRuleList.getInstance().add(new DBRule("CLIENTID", node.getId(), "=")).toList()).stream().map((cpNode) -> {
                        return cpNode.getRolekey();
                    }).toList();
                    //权限过滤有角色授权或默认全部授权的才能被加载
                    return clientPostkeys.size() == 0 || clientPostkeys.stream()
                            .anyMatch(userRolekeys::contains);
                }).toList();
                TestLog.log(testLogs, "用户客户端：" + allClients.stream().map((node) -> {
                    return node.getTitle();
                }).collect(Collectors.joining(",")));
                if (allClients.size() <= 0) {
                    return null;
                }
            }
            List<LlmClient> ableClients = allClients;
            /**
             * 根据指令过滤
             **/
            {
                if (appkey != null) {
                    ableClients = allClients.stream().filter((node) -> {
                        //客户端有当前功能
                        return Arrays.stream(node.getAppkeys().split(",")).toList().contains(appkey.name());
                    }).toList();
                }
                if (ableClients.size() <= 0) {
                    //如果没有符合的实现类，就从tal中取通用的
                    ableClients = allClients.stream().filter(node -> StringUtils.isBlank(node.getAppkeys())).toList();
                }
                if (ableClients.size() <= 0) {
                    //如果没有符合的实现类，就从tal中取通用的
                    ableClients = allClients;
                }
                TestLog.log(testLogs, "可用客户端：" + ableClients.stream().map((node) -> {
                    return node.getTitle();
                }).collect(Collectors.joining(",")));
            }
            /**
             * 选择最终客户端（随机选择）
             **/
            {
                // 获取类的Class对象
                Class<?> clazz = null;
                Farm2ClientInter instance = null;
                try {
                    int randomNumber = (int) (Math.random() * ableClients.size());
                    instance = (Farm2ClientInter) FarmBeanUtils.getInstance(ableClients.get(randomNumber).getImplclass());
                    instance.init(ableClients.get(randomNumber));
                    clientImpl = instance;
                    TestLog.log(testLogs, "最优客户端：" + ableClients.get(randomNumber).getTitle());
                    //加入缓存
                    FarmCaches.getInstance().putCacheData(cacheKey, clientImpl, FarmCacheKeys.LLM_CLIENT);
                } catch (Exception e) {
                    clientImpl = null;
                }
            }
        }
        return clientImpl;
    }


    @Override
    public Farm2EmbedClientInter getEmbeddingClient() {
        return (Farm2EmbedClientInter) getClient(LlmFuncKeyEnum.EMB, null, null, null);
    }

    @Override
    public Farm2LlmClientInter getTalkClient(LlmCommandModelEnum appkey) {
        return (Farm2LlmClientInter) getClient(LlmFuncKeyEnum.TALK, appkey, null, null);
    }

    @Override
    public Farm2EmbedClientInter getEmbeddingClient(String llmClientId) {
        LlmClient llmClient = llmClientDao.findById(llmClientId);
        Farm2EmbedClientInter instance = null;
        try {
            instance = (Farm2EmbedClientInter) FarmBeanUtils.getInstance(llmClient.getImplclass());
            instance.init(llmClient);
        } catch (Exception e) {
            log.error(e.getMessage(), e);
        }
        return instance;
    }

    @Override
    public Farm2EmbedClientInter getEmbeddingClient(String loginName, TestLog testLogs) {
        return (Farm2EmbedClientInter) getClient(LlmFuncKeyEnum.EMB, null, loginName, testLogs);
    }

    @Override
    public Farm2LlmClientInter getTalkClient(LlmCommandModelEnum appKey, String loginName, TestLog testLogs) {
        return (Farm2LlmClientInter) getClient(LlmFuncKeyEnum.TALK, appKey, loginName, testLogs);
    }

    @Override
    public Farm2LlmClientInter getTalkClientById(String llmClientId) {
        LlmClient llmClient = llmClientDao.findById(llmClientId);
        Farm2ClientInter instance = null;
        try {
            instance = (Farm2ClientInter) FarmBeanUtils.getInstance(llmClient.getImplclass());
            instance.init(llmClient);
        } catch (Exception e) {
            log.error(e.getMessage(), e);
        }
        return (Farm2LlmClientInter) instance;
    }
}
