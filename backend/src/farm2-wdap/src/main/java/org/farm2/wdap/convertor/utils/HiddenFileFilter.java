package org.farm2.wdap.convertor.utils;

import java.io.File;
import java.io.FilenameFilter;

/**
 * 过滤掉隐藏文件的 FilenameFilter 实现。
 * 判断标准：
 * 1. 文件名以 "." 开头（如 .DS_Store, .gitignore）
 * 2. 文件被操作系统标记为隐藏（File.isHidden() 返回 true）
 */
public class HiddenFileFilter implements FilenameFilter {

    @Override
    public boolean accept(File dir, String name) {
        // 构造完整的 File 对象以便检查属性
        File file = new File(dir, name);

        // 如果是目录，通常不视为“隐藏文件”问题，但根据需求可保留或排除
        // 此处我们只关心“非隐藏的普通文件”，所以如果是目录也返回 false（可选）
        // 如果你希望保留非隐藏目录，可移除 isFile() 判断

        // 排除以 '.' 开头的文件（Unix 风格隐藏文件）
        if (name.startsWith(".")) {
            return false;
        }

        // 排除系统级隐藏文件（Windows 等）
        if (file.isHidden()) {
            return false;
        }

        // 可选：只接受普通文件（排除子目录）
        // 如果你希望列出非隐藏目录，去掉下面这行
        if (!file.isFile()) {
            return false;
        }

        return true;
    }
}