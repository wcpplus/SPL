package org.farm2.external.controller.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * v0.4.2 I 企微自助绑定请求
 * <p>
 * 用于 {@code POST /api/wecom/oauth/self-bind}。调用方是企微 App 内的 callback 页（匿名用户，未登录 SKC）。
 * <p>
 * 密码走 sysadmin 同款 SHA256+盐双哈希（与 /api/login/auth 一致）：客户端先调
 * {@code POST /api/login/info} 拿 {@code webcode} + {@code syscode}，再算
 * {@code webPassword = SHA256(webcode.val + syscode + SHA256(syscode + raw))}。
 *
 * <p><b>为什么用 qrKey 而非 outerId</b>：qrKey 是 callback 阶段写到 cache 的 "UNBOUND:{outerId}"，
 * 客户端拿到后无需再传 outerId 也不暴露数据库 ID。cache 同时承担"防 CSRF / 防止绑到非 UNBOUND 态"
 * 两个职责——只有处于"未绑定"中间态的 qrKey 才允许自绑，避免劫持者用旧 qrKey 改他人绑定。
 *
 * @author wecom-integration 2026-08-30
 */
@Data
public class WecomSelfBindRequest {

    /** 扫码登录中间态 key（callback 阶段由服务端写入 cache，值 = "UNBOUND:{outerId}"） */
    @NotBlank(message = "qrKey 不能为空")
    private String qrKey;

    /** 要绑定的本地用户登录名（LOCAL_USER.LOGINNAME） */
    @NotBlank(message = "登录名不能为空")
    private String loginname;

    /** 来自 /api/login/info 返回的 webcode.code（用于服务端 getSaltByCode 兑换 webcode.val） */
    @NotBlank(message = "code 不能为空")
    private String code;

    /** 客户端编码后的 webPassword（双 SHA256 哈希，原文密码不落盘不传服务端） */
    @NotBlank(message = "password 不能为空")
    private String password;
}
