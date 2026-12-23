package org.farm2.social.service;

import org.farm2.social.domain.UserMessage;
import org.farm2.tools.db.DataQuery;
import org.farm2.tools.db.DataResult;
import org.farm2.tools.web.dto.IdDto;

import java.util.List;

/**
 * 用户消息
 *
 * @author cbtg自动生成  2025-4-23 10:29:47
 */
public interface UserMessageServiceInter {

    // ==================== 业务方法（推荐使用） ====================

    /**
     * 给指定用户发一条站内消息（content 支持 HTML）
     *
     * <p>架构红线：仅事件消息规则执行器（EventSendMessagesHandle）可调用；
     * 业务代码发通知一律走"发事件 + 管理员配置事件消息规则"（docs/2-开发指南/开发规范/SPL事件与消息开发规范.md）。
     *
     * @param title   消息标题
     * @param content 消息正文（HTML）
     * @param userKey 接收人 loginname（不是用户表主键 id）
     */
    public void sendMsg(String title, String content, String userKey);

    /**
     * 获得我的未读消息
     *
     * @return
     */
    public int getMyMessagesNum();

    /**
     * 用户全部消息已读
     */
    public void readAll();

    public UserMessage read(String id);

    // ==================== 模板 CRUD（代码生成器保留，业务一般不直接调用） ====================

    public UserMessage insertUserMessageEntity(UserMessage userMessage);

    public UserMessage editUserMessageEntity(UserMessage userMessage);

    public void delUserMessage(String id);

    public UserMessage getUserMessageById(String id);

    public List<UserMessage> getUserMessages(DataQuery query);

    public DataResult searchUserMessage(DataQuery query, boolean isCache);

    public int getUserMessageNum(DataQuery query);

    public int getNum(DataQuery query);
    /*[tree：树形结构使用]
    public void moveTreeNode(List<String> ids, String id);
    
    void autoSort(List<String> ids);
    */
}
