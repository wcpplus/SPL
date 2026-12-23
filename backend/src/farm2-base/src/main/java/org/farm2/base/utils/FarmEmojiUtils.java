package org.farm2.base.utils;

import com.vdurmont.emoji.EmojiParser;

import java.lang.reflect.Field;
import java.util.regex.Pattern;

public class FarmEmojiUtils {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(FarmEmojiUtils.class);

    //-------------------------处理emoji字符串-------开始--------------------------------------------

    /**
     * 处理emoji字符串
     *
     * @param bean 需要处理的对象
     */
    public static void emojiHandle(Object bean) {
        if (bean == null) {
            return;
        }

        // 获取对象的所有字段
        Field[] fields = bean.getClass().getDeclaredFields();
        for (Field field : fields) {
            // 只处理字符串类型的字段
            if (field.getType() == String.class) {
                try {
                    // 允许访问私有字段
                    field.setAccessible(true);

                    // 获取字段值
                    String value = (String) field.get(bean);
                    if (value != null) {
                        // 删除emoji字符
                        String filteredValue = removeEmoji(value);

                        // 将过滤后的值重新设置回字段
                        field.set(bean, filteredValue);
                    }
                } catch (IllegalAccessException e) {
                    log.error("处理emoji字段失败", e);
                }
            }
        }
    }

    /**
     * 删除字符串中的emoji字符
     *
     * @param input 输入字符串
     * @return 过滤后的字符串
     */
    public static String removeEmoji(String input) {
        return EmojiParser.removeAllEmojis(input);
    }

//------------------------处理emoji字符串-----------结束------------------------------------------
}
