package org.farm2.aiflow.app.chunker.impl;

import lombok.extern.slf4j.Slf4j;
import org.farm2.aiflow.app.chunker.inter.FarmChunkerInter;
import org.farm2.aiflow.app.model.SkcChunk;
import org.farm2.aiflow.app.paras.enums.JsonParamFieldType;
import org.farm2.aiflow.app.paras.model.JsonParamFieldModel;
import org.farm2.base.process.FarmProcessKey;
import org.farm2.base.process.FarmProcessUtils;
import org.farm2.tools.web.Farm2HtmlUtils;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 基于完整句子的滑动窗口切片器（重叠区也保证完整句子）
 * - 每个分块由完整句子组成，不切割句子。
 * - 重叠区域也必须是完整句子，且长度至少达到配置值。
 * - 确保语义连贯性，防止关键词被截断。
 * - 支持 Markdown 格式：通过"区间标注"保护图片/链接/代码等元素不被切断。
 *
 * 【长度计量原则】所有长度判断（chunk_size、重叠区长度、硬切窗口）一律基于真实文本字符数。
 * 历史上曾用"占位符替换"保护 Markdown 元素，长度计量作用在替换后的短占位符上：
 * 遇到 OCR 文本中的"假粗体"（如 \multirow{9}{*}{...} 的星号对可相距数千字符）或
 * base64 图片时，数千字符被压成 16 字符占位符，还原后单片膨胀到数千字（巨型块 bug），
 * 且硬切可能切穿占位符，留下 {{XXX_n}} 字面量残留。改为区间标注后该类问题从根上消除：
 * 区间只影响"句子结束符识别"和"断点选择"，不影响长度计量。
 */
@Slf4j
public class OverlapWindowChunker implements FarmChunkerInter {

    // Markdown 图片匹配模式: ![alt](url)
    private static final Pattern MARKDOWN_IMAGE_PATTERN = Pattern.compile("!\\[([^\\]]*)\\]\\(([^)]+)\\)");

    // Markdown 链接匹配模式: [text](url)
    private static final Pattern MARKDOWN_LINK_PATTERN = Pattern.compile("\\[([^\\]]+)\\]\\(([^)]+)\\)");

    // Markdown 粗体/斜体标记
    private static final Pattern MARKDOWN_BOLD_ITALIC_PATTERN = Pattern.compile("(\\*{1,3}|_{1,3})(.+?)\\1");

    // Markdown 代码块标记
    private static final Pattern MARKDOWN_CODE_BLOCK_PATTERN = Pattern.compile("```[\\s\\S]*?```");

    // Markdown 行内代码标记
    private static final Pattern MARKDOWN_INLINE_CODE_PATTERN = Pattern.compile("`[^`]+`");

    private static final int MIN_CHUNK_LENGTH = 10;

    /**
     * 粗体/斜体区间的最大保护长度：真粗体极少超过该值。
     * OCR/LaTeX 残留文本（如 \multirow{9}{*}{...}）中两个星号可相距数千字符，
     * 不设上限会把整页标注为"粗体"，页内句子结束符被全部跳过（退化为无标点长串）。
     */
    private static final int MAX_BOLD_ITALIC_SPAN = 300;

    @Override
    public String getTitle() {
        return "基于完整句子的重叠窗口切片（支持Markdown）v2.0";
    }

    @Override
    public String getModelKey() {
        return "CHUNKER_OVERLAP_WINDOW";
    }

    @Override
    public String getDescription() {
        return "按完整句子切分，重叠区域也必须是完整句子；支持Markdown格式，保护图片和格式标记不被切割。";
    }

    @Override
    public List<JsonParamFieldModel> getParams() {
        return List.of(
                JsonParamFieldModel.getInstance("chunk_size", "单个分块最大字符数", JsonParamFieldType.NUMBER, 800),
                JsonParamFieldModel.getInstance("min_overlap_chars", "最小重叠字符数（必须≥1）", JsonParamFieldType.NUMBER, 50)
        );
    }

    /**
     * 执行基于完整句子的滑动窗口切片（支持Markdown格式）
     *
     * @param text       待处理文本（可能是Markdown格式）
     * @param params     {chunk_size: 500, min_overlap_chars: 20}
     * @param processkey 进度跟踪键
     * @return 分块列表，每个块包含完整句子，且长度不超过 chunk_size（极短尾段合并除外）
     */
    @Override
    public List<SkcChunk> run(String text, Map<String, Object> params, List<SkcChunk> SkcChunks, FarmProcessKey processkey) {
        if (text == null || text.trim().isEmpty()) {
            return Collections.emptyList();
        }

        // 如果输入是HTML，转换为Markdown
        if (text.contains("<") && text.contains(">")) {
            text = Farm2HtmlUtils.getMarkdownTextByHtml(text);
        }
        if (!params.containsKey("chunk_size")) {
            throw new IllegalArgumentException("缺少必需参数：chunk_size");
        }
        if (!params.containsKey("min_overlap_chars")) {
            throw new IllegalArgumentException("缺少必需参数：min_overlap_chars");
        }

        int chunkSize = ((Number) params.get("chunk_size")).intValue();
        int minOverlapChars = ((Number) params.get("min_overlap_chars")).intValue();

        if (minOverlapChars < 1) {
            throw new IllegalArgumentException("min_overlap_chars 必须 ≥ 1");
        }

        List<SkcChunk> chunks = new ArrayList<>();

        // 标注 Markdown 元素区间（不改写文本；所有长度计量基于真实字符数，见类注释【长度计量原则】）
        MdSpans mdSpans = computeMarkdownSpans(text);

        int totalLength = text.length();
        int start = 0;

        ChunkBuf buf = new ChunkBuf(); // 当前正在构建的块

        // 安全保护：防止极端情况下的死循环
        int maxIterations = totalLength * 2 + 100;
        int iterationCount = 0;

        while (start < totalLength) {
            iterationCount++;
            if (iterationCount > maxIterations) {
                log.error("切片器检测到可能的死循环，强制退出。start={}, totalLength={}, iterations={}", start, totalLength, iterationCount);
                break;
            }

            // 更新进度
            FarmProcessUtils.setProcess(processkey, Math.min(99, start * 100 / totalLength));

            // 从 start 位置开始，查找下一个句子结束点（跳过 Markdown 元素内部）
            int sentenceEnd = findNextSentenceEnd(text, start, mdSpans);

            // 情况 A: 剩余文本中没有找到任何句子结束符
            if (sentenceEnd == -1) {
                // 剩余全文无标点（无标点长串）：走硬切兜底，避免单片超限触发 DB Data too long
                // （手动 trim 以保持区间偏移对齐，等价于原 remainder.trim()）
                int ts = start;
                int te = totalLength;
                while (ts < te && text.charAt(ts) <= ' ') ts++;
                while (te > ts && text.charAt(te - 1) <= ' ') te--;
                if (ts < te) {
                    appendWithHardSplit(buf, text.substring(ts, te), mdSpans.sub(ts, te), chunks, chunkSize);
                }
                break; // 退出，由末尾处理
            }

            // 提取当前句子（包含结束符）
            String nextSentence = text.substring(start, sentenceEnd + 1);
            MdSpans sentenceSpans = mdSpans.sub(start, sentenceEnd + 1);

            // 情况 B: 当前块非空，且加入新句子后会超标
            if (buf.length() > 0 && buf.length() + nextSentence.length() > chunkSize) {
                // 1. 提交当前已构建好的块
                chunks.add(createChunk(buf.text()));

                // 2. 尝试从刚提交的块中提取重叠区
                String overlapText = extractOverlapFromLastChunk(buf.text(), minOverlapChars, buf.spans());

                // 【关键修复点】防止死循环：重叠区 + 当前句子超过 chunkSize 时必须放弃重叠，
                // 否则下一次循环会再次进入此分支且 start 未变，导致死循环。
                if (overlapText == null || overlapText.length() + nextSentence.length() > chunkSize) {
                    // 放弃重叠，以当前句子作为新块起点；
                    // 新句本身超 chunkSize（无标点长串）时必须走硬切兜底——
                    // 若直接整块放入新块，超长句会绕过情况C的兜底，
                    // 在下一轮情况B的提交点（不检查长度）被整块提交，产生巨型块
                    ChunkBuf newBuf = new ChunkBuf();
                    appendWithHardSplit(newBuf, nextSentence, sentenceSpans, chunks, chunkSize);
                    buf = newBuf;
                    start = sentenceEnd + 1; // 推进指针
                    continue;
                }

                // 3. 正常情况：重叠区 + 当前句子 <= chunkSize
                // 重置当前块为重叠区，并立即加入当前句子
                MdSpans overlapSpans = buf.tailSpans(buf.length() - overlapText.length());
                buf = new ChunkBuf();
                buf.append(overlapText, overlapSpans);
                buf.append(nextSentence, sentenceSpans);
                start = sentenceEnd + 1; // 推进指针
            } else {
                // 情况 C: 当前块为空，或者加入新句子后不超标
                // 但单句本身可能 > chunkSize（无标点长串），需走硬切兜底
                if (nextSentence.length() > chunkSize) {
                    appendWithHardSplit(buf, nextSentence, sentenceSpans, chunks, chunkSize);
                } else {
                    buf.append(nextSentence, sentenceSpans);
                }
                start = sentenceEnd + 1; // 推进指针
            }

            // 情况 D: 检查当前块是否在加入句子后刚好达到或超过最大长度
            if (buf.length() >= chunkSize) {
                chunks.add(createChunk(buf.text()));

                // 为下一块准备重叠区
                String overlapText = extractOverlapFromLastChunk(buf.text(), minOverlapChars, buf.spans());
                if (overlapText != null) {
                    MdSpans overlapSpans = buf.tailSpans(buf.length() - overlapText.length());
                    buf = new ChunkBuf();
                    buf.append(overlapText, overlapSpans);
                } else {
                    // 若不够长，清空重新开始
                    buf = new ChunkBuf();
                }
            }
        }

        // 处理最后剩下的内容
        if (!buf.isEmpty()) {
            String content = buf.text();
            // 手动 trim 并保持区间偏移对齐（等价于原 remainingContent.trim()）
            int ts = 0;
            int te = content.length();
            while (ts < te && content.charAt(ts) <= ' ') ts++;
            while (te > ts && content.charAt(te - 1) <= ' ') te--;
            if (ts < te) {
                String remainingContent = content.substring(ts, te);
                MdSpans remainingSpans = buf.spans().sub(ts, te);
                // 如果剩余内容太短，尝试合并到前一个分片
                if (remainingContent.length() < MIN_CHUNK_LENGTH && !chunks.isEmpty()) {
                    appendToLastChunk(chunks, remainingContent);
                } else {
                    // 末尾硬切兜底：防止 buf 因边界条件累积超 chunkSize（无标点长串场景）
                    List<String> tailPieces = hardSplit(remainingContent, chunkSize, remainingSpans);
                    for (int i = 0; i < tailPieces.size(); i++) {
                        String piece = tailPieces.get(i);
                        // 极短尾段合并到上一个分片（保留原"短尾合并"行为）
                        if (i == tailPieces.size() - 1 && piece.length() < MIN_CHUNK_LENGTH && !chunks.isEmpty()) {
                            appendToLastChunk(chunks, piece);
                        } else {
                            chunks.add(createChunk(piece));
                        }
                    }
                }
            }
        }

        // 确保进度完成
        FarmProcessUtils.setProcess(processkey, 100);

        return chunks;
    }

    /**
     * 标注 Markdown 元素区间：只记录位置、不改写文本。
     * 不同模式的命中可能重叠（如图片语法包含链接语法），统一排序后合并，保证区间升序且互不重叠。
     */
    private MdSpans computeMarkdownSpans(String text) {
        List<int[]> spans = new ArrayList<>();
        collectSpans(text, MARKDOWN_CODE_BLOCK_PATTERN, spans, Integer.MAX_VALUE);
        collectSpans(text, MARKDOWN_IMAGE_PATTERN, spans, Integer.MAX_VALUE);
        collectSpans(text, MARKDOWN_LINK_PATTERN, spans, Integer.MAX_VALUE);
        collectSpans(text, MARKDOWN_INLINE_CODE_PATTERN, spans, Integer.MAX_VALUE);
        collectSpans(text, MARKDOWN_BOLD_ITALIC_PATTERN, spans, MAX_BOLD_ITALIC_SPAN);
        if (spans.isEmpty()) {
            return MdSpans.EMPTY;
        }
        spans.sort(Comparator.comparingInt(s -> s[0]));
        List<int[]> merged = new ArrayList<>();
        for (int[] s : spans) {
            int[] last = merged.isEmpty() ? null : merged.get(merged.size() - 1);
            if (last != null && s[0] <= last[1]) {
                last[1] = Math.max(last[1], s[1]);
            } else {
                merged.add(s);
            }
        }
        return new MdSpans(merged);
    }

    /**
     * 收集某个模式的命中区间；超过 maxSpanLength 的命中视为噪声不参与标注
     */
    private void collectSpans(String text, Pattern pattern, List<int[]> spans, int maxSpanLength) {
        Matcher matcher = pattern.matcher(text);
        while (matcher.find()) {
            if (matcher.end() - matcher.start() <= maxSpanLength) {
                spans.add(new int[]{matcher.start(), matcher.end()});
            }
        }
    }

    /**
     * 找到从 start 位置开始的下一个句子结束位置（跳过 Markdown 元素内部）
     */
    private int findNextSentenceEnd(String text, int start, MdSpans spans) {
        for (int i = start; i < text.length(); i++) {
            if (isSentenceEnd(text.charAt(i)) && !spans.contains(i)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 判断字符是否为句子结束符
     * ．(U+FF0E 全角点)：OCR/扫描件文本常以其作句号，缺失会把整页误判为一个长句
     */
    private boolean isSentenceEnd(char c) {
        return c == '。' || c == '！' || c == '？' || c == '.' || c == '!' || c == '?' || c == '．';
    }

    /**
     * 判断字符是否为硬切时的软断点
     */
    private boolean isSoftBreakChar(char c) {
        return c == ' ' || c == '\n' || c == '\r' || c == '\t'
                || c == '，' || c == '、' || c == '；' || c == '：'
                || c == '。' || c == '！' || c == '？'
                || c == ',' || c == ';' || c == ':'
                || c == '.' || c == '!' || c == '?';
    }

    /**
     * 从块末尾提取重叠区，要求：
     * - 至少包含 `minOverlapChars` 个字符；
     * - 且必须以完整句子结尾（句子结束符不在 Markdown 元素内部）；
     * - 返回最靠近末尾的完整句子片段。
     *
     * @param content         块内容
     * @param minOverlapChars 最小重叠长度
     * @param spans           content 内的 Markdown 元素区间
     * @return 重叠区字符串，若无法满足则返回 null
     */
    private String extractOverlapFromLastChunk(String content, int minOverlapChars, MdSpans spans) {
        if (content == null || content.length() < minOverlapChars) {
            return null;
        }

        if (!isSentenceEnd(content.charAt(content.length() - 1))) {
            return null;
        }

        int searchStartIndex = content.length() - minOverlapChars;
        for (int i = searchStartIndex; i >= 0; i--) {
            if (isSentenceEnd(content.charAt(i)) && !spans.contains(i)) {
                String candidate = content.substring(i + 1);
                if (candidate.length() >= minOverlapChars) {
                    return candidate;
                }
            }
        }
        return null;
    }

    private SkcChunk createChunk(String content) {
        SkcChunk chunk = new SkcChunk();
        try {
            java.lang.reflect.Field contentField = SkcChunk.class.getDeclaredField("content");
            contentField.setAccessible(true);
            contentField.set(chunk, content);
        } catch (Exception e) {
            throw new RuntimeException("创建 SkcChunk 失败", e);
        }
        return chunk;
    }

    /**
     * 把过短的尾段内容合并到上一个分片（SkcChunk.content 无公开 setter，沿用反射写入）
     */
    private void appendToLastChunk(List<SkcChunk> chunks, String extra) {
        SkcChunk lastChunk = chunks.get(chunks.size() - 1);
        try {
            java.lang.reflect.Field contentField = SkcChunk.class.getDeclaredField("content");
            contentField.setAccessible(true);
            String prevContent = (String) contentField.get(lastChunk);
            contentField.set(lastChunk, prevContent + extra);
        } catch (Exception e) {
            throw new RuntimeException("合并尾部分片失败", e);
        }
    }

    /**
     * 硬切兜底：当输入是"无标点长串"（如整段无标点代码、连续 base64、单个超长 URL）时，
     * 按句号切分的逻辑会失效，单片会膨胀到任意长度。本方法在单片超过 chunkSize 时，
     * 优先在最近的"空格 / 换行 / 制表 / 中英文逗号 / 中英文分号 / 中英文句号 / 问号 / 感叹号"
     * 处断开（跳过 Markdown 元素内部的位置），找不到软断点时按 chunkSize 硬切，
     * 保证返回的每段长度都不超过 chunkSize。
     *
     * 设计动机：aiflow_chunk_info.chunktext 字段为 MySQL TEXT（65535 字节），
     * 超长单片会触发 Data too long；与其扩字段，不如治本——保证单片有上限。
     *
     * @param spans text 内的 Markdown 元素区间，用于避免切断元素
     */
    private List<String> hardSplit(String text, int chunkSize, MdSpans spans) {
        List<String> result = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return result;
        }
        if (text.length() <= chunkSize) {
            result.add(text);
            return result;
        }
        int idx = 0;
        int len = text.length();
        while (idx < len) {
            int end = Math.min(idx + chunkSize, len);
            if (end < len) {
                int softBreak = -1;
                for (int i = end - 1; i > idx; i--) {
                    if (isSoftBreakChar(text.charAt(i)) && !spans.contains(i)) {
                        softBreak = i;
                        break;
                    }
                }
                if (softBreak > idx) {
                    end = softBreak + 1;
                } else {
                    // 无软断点：若切点落在 Markdown 元素内部，优先退到元素起点之前断开
                    int spanStart = spans.spanStartIfCutInside(end - 1);
                    if (spanStart > idx) {
                        end = spanStart;
                    }
                    // 元素覆盖整个窗口（元素本身超过 chunkSize）：保持硬切，
                    // 尺寸上限优先于元素完整性（DB TEXT 上限也不允许无限大单片）
                }
            }
            result.add(text.substring(idx, end));
            idx = end;
        }
        return result;
    }

    /**
     * 把 src 按 hardSplit 切分后逐段追加到 buf；
     * 若追加后 buf 超 chunkSize，先 flush buf 为一个 chunk 再继续。
     * 用于"无标点长串"兜底，让任何长度的 src 都能被合理切片。
     */
    private void appendWithHardSplit(ChunkBuf buf, String src, MdSpans srcSpans,
                                     List<SkcChunk> chunks, int chunkSize) {
        List<String> pieces = hardSplit(src, chunkSize, srcSpans);
        int offset = 0; // pieces 在 src 上连续排列，用累计偏移对齐区间
        for (String piece : pieces) {
            if (piece.isEmpty()) {
                continue;
            }
            MdSpans pieceSpans = srcSpans.sub(offset, offset + piece.length());
            if (buf.length() == 0) {
                buf.append(piece, pieceSpans);
            } else if (buf.length() + piece.length() <= chunkSize) {
                buf.append(piece, pieceSpans);
            } else {
                // 碎片段（如硬切退到元素起点前产生的 1-2 字符前缀）不单独成块，
                // 并入上一块（与"短尾合并"同语义，超限幅度同样在 +9 字符以内）
                if (buf.length() < MIN_CHUNK_LENGTH && !chunks.isEmpty()) {
                    appendToLastChunk(chunks, buf.text());
                } else {
                    chunks.add(createChunk(buf.text()));
                }
                buf.clear();
                buf.append(piece, pieceSpans);
            }
            offset += piece.length();
        }
    }

    /**
     * 当前构建中的分块：文本 + 其内部的 Markdown 元素区间（相对偏移）
     */
    private static class ChunkBuf {
        private final StringBuilder sb = new StringBuilder();
        private final List<int[]> spans = new ArrayList<>();

        int length() {
            return sb.length();
        }

        boolean isEmpty() {
            return sb.length() == 0;
        }

        String text() {
            return sb.toString();
        }

        void append(String segment, MdSpans segmentSpans) {
            int base = sb.length();
            for (int i = 0; i < segmentSpans.size(); i++) {
                spans.add(new int[]{segmentSpans.start(i) + base, segmentSpans.end(i) + base});
            }
            sb.append(segment);
        }

        void clear() {
            sb.setLength(0);
            spans.clear();
        }

        /**
         * 区间视图（相对 sb 内容）
         */
        MdSpans spans() {
            return spans.isEmpty() ? MdSpans.EMPTY : new MdSpans(spans);
        }

        /**
         * 提取后缀 [from, length()) 的区间，平移为相对 from 的偏移
         */
        MdSpans tailSpans(int from) {
            if (spans.isEmpty()) {
                return MdSpans.EMPTY;
            }
            List<int[]> out = new ArrayList<>();
            for (int[] s : spans) {
                if (s[1] <= from) {
                    continue;
                }
                out.add(new int[]{Math.max(s[0], from) - from, s[1] - from});
            }
            return out.isEmpty() ? MdSpans.EMPTY : new MdSpans(out);
        }
    }

    /**
     * Markdown 元素区间集合：按起点升序、互不重叠的半开区间 [start, end)
     */
    private static class MdSpans {
        static final MdSpans EMPTY = new MdSpans(List.of());

        private final List<int[]> spans;

        MdSpans(List<int[]> spans) {
            this.spans = new ArrayList<>(spans);
        }

        int size() {
            return spans.size();
        }

        int start(int i) {
            return spans.get(i)[0];
        }

        int end(int i) {
            return spans.get(i)[1];
        }

        /**
         * pos 是否落在某个区间内（二分查找）
         */
        boolean contains(int pos) {
            int lo = 0;
            int hi = spans.size() - 1;
            while (lo <= hi) {
                int mid = (lo + hi) >>> 1;
                int[] s = spans.get(mid);
                if (pos < s[0]) {
                    hi = mid - 1;
                } else if (pos >= s[1]) {
                    lo = mid + 1;
                } else {
                    return true;
                }
            }
            return false;
        }

        /**
         * 若切点 pos（在 pos 与 pos+1 之间断开）落在某个区间内部，返回该区间起点；否则返回 -1。
         * 区间右边界恰好等于 pos+1 时视为贴边断开，不算切穿。
         */
        int spanStartIfCutInside(int pos) {
            int lo = 0;
            int hi = spans.size() - 1;
            while (lo <= hi) {
                int mid = (lo + hi) >>> 1;
                int[] s = spans.get(mid);
                if (pos < s[0]) {
                    hi = mid - 1;
                } else if (pos >= s[1]) {
                    lo = mid + 1;
                } else {
                    return s[1] > pos + 1 ? s[0] : -1;
                }
            }
            return -1;
        }

        /**
         * 提取 [a, b) 范围内的区间，裁剪并平移为相对 a 的偏移
         */
        MdSpans sub(int a, int b) {
            if (spans.isEmpty() || b <= a) {
                return EMPTY;
            }
            List<int[]> out = new ArrayList<>();
            for (int[] s : spans) {
                if (s[1] <= a) {
                    continue;
                }
                if (s[0] >= b) {
                    break;
                }
                out.add(new int[]{Math.max(s[0], a) - a, Math.min(s[1], b) - a});
            }
            return out.isEmpty() ? EMPTY : new MdSpans(out);
        }
    }
}
