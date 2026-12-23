package org.farm2.base.exception;

/**
 * 标记接口：实现该接口的异常表示其错误信息已在抛出点写入事件日志（{@code Farm2Events.emitError}）。
 * <p>
 * 用途：全局异常处理器（GlobalExceptionHandler）会把服务端错误统一写入事件日志；
 * 而某些通道（如企微 {@code WecomHttpUtils}）的失败常发生在定时任务/同步线程中，
 * 全局异常处理器覆盖不到，必须在通道抛出点自行记录。该类异常带上本标记后，
 * 若异常向上传播到全局异常处理器，处理器识别标记即跳过，避免同一错误在事件日志中重复出现。
 */
public interface FarmEventLogged {
}
