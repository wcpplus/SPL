package org.farm2.service.dto.api;

import lombok.Data;

/**
 * 接口：用户消息查询 - 请求参数
 *
 * @author cbtg自动生成
 */
@Data
public class ApiMsgQueryDto {
    /**
     * 关键字（对消息标题/内容做 like 模糊匹配，可空）
     */
    private String word;

    /**
     * 起始发送时间，14位 yyyyMMddHHmmss（包含），可空
     */
    private String startTime;

    /**
     * 结束发送时间，14位 yyyyMMddHHmmss（包含），可空
     */
    private String endTime;

    /**
     * 接收人登录名（可空）。
     * 为空时不限定接收人，返回符合其它条件的全部消息（跨用户）；
     * 非空时仅返回收件人为指定 loginname 的消息。
     */
    private String readUserKey;

    /**
     * 读状态过滤：0=未读，1=已读，null/空=不限。
     */
    private String readState;

    /**
     * 当前页（从 1 开始）；不传或 <=0 时按 1 处理。
     */
    private int page;

    /**
     * 每页数量；不传按 20 处理，最大 100。
     */
    private int pagesize;
}
