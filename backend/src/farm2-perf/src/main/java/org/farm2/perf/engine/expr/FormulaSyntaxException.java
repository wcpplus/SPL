package org.farm2.perf.engine.expr;

/**
 * 公式静态语法错误（翻译层/编译层）：消息为可直接展示给用户的中文文案。
 *
 * @author farm2-perf
 */
public class FormulaSyntaxException extends RuntimeException {
    public FormulaSyntaxException(String message) {
        super(message);
    }
}
