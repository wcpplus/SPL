package org.farm2.llm.controller;

import com.farm2.llm.client.CancellationToken;
import com.farm2.llm.client.handle.impl.LlmMessageTestHandle;
import com.farm2.llm.client.inter.Farm2EmbedClientInter;
import com.farm2.llm.client.inter.Farm2LlmClientInter;
import com.farm2.llm.client.msg.AiTextPrompt;
import org.farm2.base.utils.FarmAccessLimitUtils;
import org.farm2.files.service.ResourceFileServiceInter;
import org.farm2.llm.domain.LlmClient;
import org.farm2.llm.dto.TestMsgDto;
import org.farm2.llm.enums.LlmCommandModelEnum;
import org.farm2.llm.enums.LlmFuncKeyEnum;
import org.farm2.llm.enums.inter.LlmMsgParaEnum;
import org.farm2.llm.enums.inter.LlmMsgParam;
import org.farm2.llm.service.LlmClientRoleServiceInter;
import org.farm2.llm.service.LlmClientServiceInter;
import org.farm2.llm.utils.LlmMsgCacheUtils;
import org.farm2.tools.bean.FarmBeanUtils;
import org.farm2.tools.db.commons.FarmUUID;
import org.farm2.tools.json.FarmJsons;
import org.farm2.tools.web.FarmResponseCode;
import org.farm2.tools.web.FarmResponseResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 大模型接口
 *
 * @author cbtg自动生成  2025-2-13 22:00:30
 */
@RestController
@RequestMapping("/api/llmtest")
public class LlmClientTestController {
    @Autowired
    private LlmClientServiceInter llmClientServiceImpl;
    @Autowired
    private LlmClientRoleServiceInter llmClientRoleServiceImpl;
    @Autowired
    private ResourceFileServiceInter resourceFileServiceImpl;

    /**
     * 测试页正在进行的模型调用取消令牌，按 /creattalk 返回的 key 登记。
     * 仅供测试页“停止”按钮使用；emitter 结束（onCompletion/onTimeout/onError）即移除。
     */
    private static final Map<String, CancellationToken> ACTIVE_TOKENS = new ConcurrentHashMap<>();

    /**
     * 加载知识内容(用于编辑知识)
     *
     * @param msg 对话消息
     * @return
     */
    @PreAuthorize("@farmAction.has('llmtest.creatTalk')")
    @PostMapping("/creattalk")
    public FarmResponseResult creattalk(@RequestBody TestMsgDto msg) {
        Map<String, String> key = new HashMap<>();
        String talkKey = LlmMsgCacheUtils.cacheMsg(msg);
        key.put("key", talkKey);
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, key);
    }


    /** 测试对话流（与 creattalk/stop 同权限：v0.0.5 收回匿名豁免，防匿名烧模型额度） */
    @PreAuthorize("@farmAction.has('llmtest.creatTalk')")
    @GetMapping("/stream")
    public SseEmitter stream(@RequestParam String key) {
        FileInputStream fileInputStream = null;
        try {
            SseEmitter emitter = new SseEmitter(60000L * 3);
            TestMsgDto msg = LlmMsgCacheUtils.getMsg(key);
            LlmClient llmclient = llmClientServiceImpl.getLlmClientById(msg.getClientId());
            // 测试页取消令牌：登记后供 /stop 按 key 取消；emitter 结束即清理
            CancellationToken token = new CancellationToken();
            ACTIVE_TOKENS.put(key, token);
            emitter.onCompletion(() -> {
                ACTIVE_TOKENS.remove(key);
                token.cancel();
            });
            emitter.onTimeout(() -> ACTIVE_TOKENS.remove(key));
            emitter.onError(t -> {
                ACTIVE_TOKENS.remove(key);
                token.cancel();
            });

            boolean isHasClient = false;
            if (llmclient.getFunckey().equals(LlmFuncKeyEnum.TALK.name())) {
                isHasClient = true;
                Farm2LlmClientInter instance = (Farm2LlmClientInter) FarmBeanUtils.getInstance(llmclient.getImplclass());
                instance.init(llmclient);
                AiTextPrompt sendMsg = new AiTextPrompt(LlmCommandModelEnum.CLIENT_TEST.getMsg(llmclient.getTokensize(), new LlmMsgParam(LlmMsgParaEnum.USER_MSG, msg.getMsg())), LlmCommandModelEnum.CLIENT_TEST.getSysTipMsg(), LlmCommandModelEnum.CLIENT_TEST);
                LlmMessageTestHandle talkEmit = new LlmMessageTestHandle(emitter, msg, token);
                instance.sendMsg(sendMsg, talkEmit, token);
            }
            if (llmclient.getFunckey().equals(LlmFuncKeyEnum.EMB.name())) {
                isHasClient = true;
                Farm2EmbedClientInter instance = (Farm2EmbedClientInter) FarmBeanUtils.getInstance(llmclient.getImplclass());
                instance.init(llmclient);
                float[] embedding = instance.getEmbedding(msg.getMsg());
                emitter.send(SseEmitter.event().name("message").data(FarmJsons.toJson(embedding)));
            }
            if (llmclient.getFunckey().equals(LlmFuncKeyEnum.IMG_U.name())) {
                isHasClient = true;
                Farm2LlmClientInter instance = (Farm2LlmClientInter) FarmBeanUtils.getInstance(llmclient.getImplclass());
                instance.init(llmclient);
                AiTextPrompt sendMsg = new AiTextPrompt(LlmCommandModelEnum.CLIENT_TEST.getMsg(llmclient.getTokensize(), new LlmMsgParam(LlmMsgParaEnum.USER_MSG, msg.getMsg())), LlmCommandModelEnum.CLIENT_TEST.getSysTipMsg(), LlmCommandModelEnum.CLIENT_TEST);
                LlmMessageTestHandle talkEmit = new LlmMessageTestHandle(emitter, msg, token);
                File file = resourceFileServiceImpl.getFile(resourceFileServiceImpl.getResourceFileById(msg.getFileId(), true));
                fileInputStream = new FileInputStream(file);
                sendMsg.setFileInputStream(fileInputStream);
                instance.sendMsg(sendMsg, talkEmit, token);
            }
            if (!isHasClient) {
                throw new RuntimeException("未发现模型,key:" + key + ",clientId:" + (llmclient == null ? "无" : llmclient.getId()));
            }
            return emitter;
        } catch (Exception e) {
            return FarmAccessLimitUtils.getErrorEmitter(e);
        } finally {
            if (fileInputStream != null) {
                try {
                    fileInputStream.close();
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            }
        }

    }

    /**
     * 停止测试页正在进行的模型生成（幂等）。
     *
     * @param body 含 {@code key}（/creattalk 返回的缓存 key）
     */
    @PreAuthorize("@farmAction.has('llmtest.creatTalk')")
    @PostMapping("/stop")
    public FarmResponseResult stop(@RequestBody Map<String, String> body) {
        String key = body == null ? null : body.get("key");
        if (key == null || key.isBlank()) {
            return FarmResponseResult.getInstance(FarmResponseCode.ERROR, "缺少参数 key");
        }
        CancellationToken token = ACTIVE_TOKENS.get(key);
        if (token == null) {
            return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, Map.of("found", false));
        }
        token.cancel();
        return FarmResponseResult.getInstance(FarmResponseCode.SUCESS, Map.of("found", true));
    }
}
