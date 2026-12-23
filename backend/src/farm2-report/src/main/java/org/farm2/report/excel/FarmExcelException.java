package org.farm2.report.excel;

/**
 * Excel 组件异常：文件格式无法识别、sheet 不存在、文件损坏等不可继续的错误。
 * 业务校验错误不走本异常（走逐行回执）。
 */
public class FarmExcelException extends RuntimeException {

    public FarmExcelException(String message) {
        super(message);
    }

    public FarmExcelException(String message, Throwable cause) {
        super(message, cause);
    }
}
