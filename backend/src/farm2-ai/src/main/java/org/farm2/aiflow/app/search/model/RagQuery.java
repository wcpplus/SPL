package org.farm2.aiflow.app.search.model;

import lombok.Data;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Data
public class RagQuery {
    private String word;//向量检索关键字
    private String searchKey;//全文检索关键字
    private String embeddingClientId;//向量检索模型客户端id
    private Set<String> docModels;
    private Set<String> appids;
    private Set<String> typeids;
    private Set<String> tagkeys;
    private static final int MAX_SEARCH_TERMS = 100;
    private static final Pattern LUCENE_SPECIAL_CHARS = Pattern.compile("([+\\-!(){}\\[\\]^\"~*?:\\\\]|&&|\\|\\|)");

    /**
     * 获取清洗并安全处理后的全文检索关键字，用于构建 Lucene 查询。
     * <p>
     * 该方法对原始 {@code searchKey} 执行以下处理：
     * <ul>
     *   <li>移除所有非字母、非数字、非中文及非空白字符，防止注入或解析异常；</li>
     *   <li>按空白字符分割为词条，并过滤空字符串；</li>
     *   <li>去重以减少冗余查询条件；</li>
     *   <li>限制词条总数不超过 {@value #MAX_SEARCH_TERMS}（默认 100），避免触发 Lucene 的
     *       {@code TooManyClauses} 异常（maxClauseCount 默认为 1024）；</li>
     *   <li>对 Lucene 特殊字符（如 +, -, &&, ||, !, (, ), {, }, [, ], ^, ", ~, *, ?, :, \）进行转义，
     *       确保查询语法安全。</li>
     * </ul>
     * <p>
     * 返回结果为以空格分隔的词条字符串，可直接用于 {@code QueryParser} 解析。
     * 若原始关键字为空或仅含无效字符，则返回空字符串。
     *
     * @return 清洗、转义并截断后的安全检索关键字字符串
     */
    public String getSearchKey() {
        if (searchKey == null || searchKey.trim().isEmpty()) {
            return "";
        }

        // 1. 基础清洗：只保留字母、数字、中文、空格等安全字符（可根据需求调整）
        String cleaned = searchKey.replaceAll("[^\\p{L}\\p{N}\\s]", " ");

        // 2. 分词：按空白符分割（实际应使用与索引相同的分词器，此处简化）
        List<String> terms = Arrays.stream(cleaned.split("\\s+"))
                .map(String::trim)
                .filter(term -> !term.isEmpty())
                .distinct() // 去重
                .limit(MAX_SEARCH_TERMS) // 限制数量
                .map(this::escapeLuceneSpecialChars) // 转义
                .collect(Collectors.toList());

        // 3. 拼接为 AND 或 OR 查询格式（根据业务需求）
        // 这里返回空格分隔，由上层构建 QueryParser 查询（如 "term1 term2 term3"）
        return String.join(" ", terms);
    }

    private String escapeLuceneSpecialChars(String term) {
        return LUCENE_SPECIAL_CHARS.matcher(term).replaceAll("\\\\$1");
    }

    /**
     * @param vactorWord        向量检索关键字
     * @param indexWord         全文检索关键字
     * @param embeddingClientId
     * @return
     */
    public static RagQuery getInstance(String vactorWord, String indexWord, String embeddingClientId) {
        RagQuery query = new RagQuery();
        query.setWord(vactorWord);
        query.setEmbeddingClientId(embeddingClientId);
        query.setSearchKey(indexWord);
        return query;
    }

    public static RagQuery getInstance(String indexWord, String embeddingClientId) {
        RagQuery query = new RagQuery();
        query.setWord(indexWord);
        query.setEmbeddingClientId(embeddingClientId);
        query.setSearchKey(indexWord);
        return query;
    }

    public static RagQuery getInstance(String indexWord, String embeddingClientId, Set<String> docModels) {
        RagQuery query = new RagQuery();
        query.setWord(indexWord);
        query.setEmbeddingClientId(embeddingClientId);
        query.setSearchKey(indexWord);
        query.docModels = docModels;
        return query;
    }

    public static RagQuery getInstance(String vactorWord, String indexWord, String embeddingClientId, Set<String> docModels) {
        RagQuery query = new RagQuery();
        query.setWord(vactorWord);
        query.setEmbeddingClientId(embeddingClientId);
        query.setSearchKey(indexWord);
        query.docModels = docModels;
        return query;
    }
}
