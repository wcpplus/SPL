package org.farm2.wdap.convertor.utils;

import java.util.ArrayList;
import java.util.List;

/**
 * 转换结果
 */

public class ConvertResult {
    private boolean isSuccess;
    private List<String> fileModels = new ArrayList<>();
    /**
     * 附加说明（如"跳过执行"的原因），流程引擎会把它拼进任务转换日志，
     * 便于在任务日志中看到"执行成功-xxx：跳过原因"而不只是干巴巴的成功/失败
     */
    private String note;

    public ConvertResult(boolean isSuccess) {
        this.isSuccess = isSuccess;
    }

    public void addFileModel(String modelKey) {
        fileModels.add(modelKey);
    }

    public List<String> getFileModels() {
        return fileModels;
    }
    public boolean isSuccess() {
        return isSuccess;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }
}
