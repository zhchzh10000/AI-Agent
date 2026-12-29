package com.wanji.know.document;

import cn.hutool.core.util.StrUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 知识库「智能分块」器：把结构化 Markdown 流切成语义合理、大小受控的 chunk。
 *
 * <p>输入为附件同款提取器产出的结构化 Markdown，可能携带 {@code 【第N页】} 页游标（来自
 * {@code CollectingPdfStripper} / {@code MarkdownPdfParser}；纯 Office 无页游标）。
 * 页游标仅用于标注段落/表格来自哪一页，<b>不作为强制切点</b>——从而修复“句子/表格被换页切断”的问题。</p>
 *
 * <p>边界规则（优先级从高到低）：</p>
 * <ol>
 *   <li><b>块完整性</b>：不切断表格；标题与其后续内容不分离。</li>
 *   <li><b>边界候选</b>：切点优先落在“标题切换 / 空行段落边界 / 列表块边界 / 代码块边界”。</li>
 *   <li><b>大小约束</b>：软上限（默认 1800 字，到点即封块）、硬上限（默认 3000 字）。
 *       超硬上限时从最后一个块边界封；若单块（超长段落）本身超硬上限，按句/空行切分以保住翻译链；超大表格优先整体保留。</li>
 * </ol>
 *
 * <p>每个 chunk 输出 {@link Segment#content()}（保留空白/结构，已剥离页游标）与
 * {@link Segment#startPage()}（起始页，单整数，供检索/引用）。</p>
 *
 * @author wanji
 * @date 2026-08-25
 */
public class KbSmartSegmenter {

    /** 软上限：累计到该长度即封块（字/字符数）。 */
    private final int softMaxChars;
    /** 硬上限：单块不应超过该长度；超过的段落按句切、超长表格整体保留。 */
    private final int hardMaxChars;
    /**
     * 兜底上限：对所有块类型（含被「完整性优先」保留下来的超大表格、无标点无换行的超长段）强制的最终长度上限。
     * 作用是把任何单 chunk 都约束在 embedding 模型上下文长度之内，堵住“超长表格/超长段越界”这一漏网路径。
     */
    private final int maxChunkChars;

    public KbSmartSegmenter() {
        this(1800, 3000, 8000);
    }

    public KbSmartSegmenter(int softMaxChars, int hardMaxChars) {
        this(softMaxChars, hardMaxChars, 8000);
    }

    public KbSmartSegmenter(int softMaxChars, int hardMaxChars, int maxChunkChars) {
        this.softMaxChars = Math.max(200, softMaxChars);
        this.hardMaxChars = Math.max(this.softMaxChars, hardMaxChars);
        // 兜底上限不得低于硬上限，保证安全网只做“紧缩”不做“放大”。
        this.maxChunkChars = Math.max(this.hardMaxChars, maxChunkChars);
    }

    /** 一个语义块：type 用于决定是否可切、是否强制边界、page 为块起始页。 */
    private record Block(BlockType type, String text, int page) {
    }

    private enum BlockType {
        HEADING, TABLE, LIST, PARAGRAPH, CODE
    }

    /** 分块结果：内容（保留结构、无页游标）+ 起始页。 */
    public record Segment(String content, int startPage) {
    }

    private static final Pattern PAGE_MARKER = Pattern.compile("^【第\\s*(\\d+)\\s*页】\\s*$");
    private static final Pattern HEADING = Pattern.compile("^#{1,6}\\s+.*$");
    private static final Pattern FENCE_OPEN = Pattern.compile("^```");
    /** 表格行：以 | 开头（含分隔行 |---|）。 */
    private static final Pattern TABLE_ROW = Pattern.compile("^\\s*\\|.*\\|.*$");
    /** 列表行：- * + 或 数字. 开头。 */
    private static final Pattern LIST_ROW = Pattern.compile("^(\\s*[-*+]\\s+|\\s*\\d+[.、]\\s+).*");

    /**
     * 对结构化 Markdown 做语义分块。
     *
     * @param markdown 带（或未带）{@code 【第N页】} 页游标的结构化 Markdown 流
     * @return 有序的 chunk 列表（内容已剥离页游标、保留空白结构；startPage 从 1 起）
     */
    public List<Segment> segment(String markdown) {
        List<Segment> result = new ArrayList<>();
        if (StrUtil.isBlank(markdown)) {
            return result;
        }
        List<Block> blocks = tokenize(markdown);
        if (blocks.isEmpty()) {
            return result;
        }

        List<Block> current = new ArrayList<>();
        int currentChars = 0;
        for (Block block : blocks) {
            // 标题：若当前已有内容，则把标题作为新块起点（标题与后续内容同块更稳）。
            if (block.type() == BlockType.HEADING) {
                if (!current.isEmpty()) {
                    flush(result, current, currentChars);
                    current = new ArrayList<>();
                    currentChars = 0;
                }
                addBlock(current, block);
                currentChars += block.text().length();
                // 标题块落到目标长度附近时，先不急着切：等后续段落决定，但若标题已很长则封。
                if (currentChars >= hardMaxChars && !current.isEmpty()) {
                    flush(result, current, currentChars);
                    current = new ArrayList<>();
                    currentChars = 0;
                }
                continue;
            }

            // 表格：原子块，绝不切割。
            if (block.type() == BlockType.TABLE) {
                if (!current.isEmpty() && currentChars + block.text().length() > hardMaxChars) {
                    flush(result, current, currentChars);
                    current = new ArrayList<>();
                    currentChars = 0;
                }
                addBlock(current, block);
                currentChars += block.text().length();
                // 超大表格整体保留（完整性优先于大小约束）。
                if (currentChars >= hardMaxChars && !current.isEmpty()) {
                    flush(result, current, currentChars);
                    current = new ArrayList<>();
                    currentChars = 0;
                }
                continue;
            }

            // 段落/列表/代码：普通块。先处理“超长单块”按句/空行切分。
            if (block.text().length() > hardMaxChars) {
                if (!current.isEmpty()) {
                    flush(result, current, currentChars);
                    current = new ArrayList<>();
                    currentChars = 0;
                }
                splitLongBlock(result, block);
                continue;
            }

            // 追加普通块；到软上限即封（段落边界是干净切点）。
            boolean wouldExceed = currentChars + block.text().length() > hardMaxChars;
            if (!current.isEmpty() && (currentChars >= softMaxChars || wouldExceed)) {
                flush(result, current, currentChars);
                current = new ArrayList<>();
                currentChars = 0;
            }
            addBlock(current, block);
            currentChars += block.text().length();
        }
        if (!current.isEmpty()) {
            flush(result, current, currentChars);
        }
        // 兜底安全网：任何块类型（含整块保留的超大表格、无标点无换行的超长段）超上限一律按行强切，
        // 确保单 chunk 永远不越过 embedding 模型上下文长度。
        List<Segment> capped = new ArrayList<>(result.size());
        for (Segment seg : result) {
            if (seg.content().length() > maxChunkChars) {
                capped.addAll(splitOversized(seg));
            } else {
                capped.add(seg);
            }
        }
        return capped;
    }

    /**
     * 把超过 {@link #maxChunkChars} 的单 chunk 切成若干 ≤ 上限的子块。
     * 表格块保留表头（首行）作为每个子块的前缀，便于检索/理解列语义；其余类型直接按行聚块。
     * 若存在既无换行也无标点的超长单行，按字符位置硬切——保证「任意子块 ≤ 上限」恒成立。
     */
    private List<Segment> splitOversized(Segment seg) {
        String content = seg.content();
        String[] lines = content.split("\n", -1);
        String header = "";
        int firstData = 0;
        // 表格块：首行若为表头（|...|），抽出作为每个子块前缀。
        if (lines.length > 1 && TABLE_ROW.matcher(lines[0].trim()).matches()) {
            header = lines[0] + "\n";
            firstData = 1;
        }
        int dataCap = Math.max(1, maxChunkChars - header.length()); // 数据区可用长度（≥1 防死循环）
        List<Segment> out = new ArrayList<>();
        StringBuilder sb = new StringBuilder(header);
        for (int i = firstData; i < lines.length; i++) {
            String line = lines[i];
            if (line.isEmpty()) {
                continue;
            }
            // 单行本身超可用上限（无标点无换行的超长段）：先封掉当前累积，再把该行按字符硬切。
            if (line.length() > dataCap) {
                if (sb.length() > header.length()) {
                    out.add(new Segment(sb.toString().trim(), seg.startPage()));
                }
                sb.setLength(0);
                for (int start = 0; start < line.length(); start += dataCap) {
                    int end = Math.min(start + dataCap, line.length());
                    String sub = header + line.substring(start, end);
                    out.add(new Segment(sub.trim(), seg.startPage()));
                }
                continue;
            }
            String candidate = line + "\n";
            // 子块已到上限 → 封块重开（重开头补表头）。
            if (sb.length() > header.length() && sb.length() + candidate.length() > maxChunkChars) {
                out.add(new Segment(sb.toString().trim(), seg.startPage()));
                sb.setLength(0);
                if (!header.isEmpty()) {
                    sb.append(header);
                }
            }
            sb.append(candidate);
        }
        if (sb.length() > header.length() || !header.isEmpty()) {
            out.add(new Segment(sb.toString().trim(), seg.startPage()));
        }
        return out;
    }

    private void flush(List<Segment> out, List<Block> current, int currentChars) {
        StringBuilder sb = new StringBuilder(currentChars + 16);
        int startPage = current.get(0).page();
        for (Block b : current) {
            sb.append(b.text());
        }
        String content = sb.toString().trim();
        if (StrUtil.isNotBlank(content)) {
            out.add(new Segment(content, startPage));
        }
    }

    private void addBlock(List<Block> current, Block b) {
        current.add(b);
    }

    /** 超长普通块（非表格）按句子/空行切成不超过硬上限的若干段，各自成 chunk。 */
    private void splitLongBlock(List<Segment> out, Block block) {
        String[] sentences = block.text().split("(?<=[。！？!?；;])\\s*|\n+");
        StringBuilder sb = new StringBuilder();
        int page = block.page();
        for (String sent : sentences) {
            if (StrUtil.isBlank(sent)) {
                continue;
            }
            if (sb.length() + sent.length() > hardMaxChars && sb.length() > 0) {
                out.add(new Segment(sb.toString().trim(), page));
                sb.setLength(0);
            }
            sb.append(sent);
            if (!sent.endsWith("\n")) {
                sb.append("\n");
            }
        }
        if (sb.length() > 0) {
            out.add(new Segment(sb.toString().trim(), page));
        }
    }

    /** 把 Markdown 流解析成块序列；页游标只更新当前页，不进入内容。 */
    private List<Block> tokenize(String markdown) {
        List<Block> blocks = new ArrayList<>();
        String[] lines = markdown.split("\\n", -1);
        int currentPage = 1;

        int i = 0;
        while (i < lines.length) {
            String line = lines[i];
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                i++;
                continue;
            }

            // 页游标：更新当前页，不计入内容。
            Matcher pm = PAGE_MARKER.matcher(trimmed);
            if (pm.matches()) {
                currentPage = parseIntOr(pm.group(1), 1);
                i++;
                continue;
            }

            // 代码块
            if (FENCE_OPEN.matcher(trimmed).find()) {
                StringBuilder sb = new StringBuilder(line).append('\n');
                i++;
                boolean closed = false;
                while (i < lines.length) {
                    sb.append(lines[i]).append('\n');
                    if (FENCE_OPEN.matcher(lines[i].trim()).find()) {
                        closed = true;
                        i++;
                        break;
                    }
                    i++;
                }
                if (!closed) {
                    // 未闭合也保留
                }
                blocks.add(new Block(BlockType.CODE, sb.toString(), currentPage));
                continue;
            }

            // 标题
            if (HEADING.matcher(trimmed).find()) {
                blocks.add(new Block(BlockType.HEADING, line + "\n", currentPage));
                i++;
                continue;
            }

            // 表格：连续 | 行聚成一个表块
            if (TABLE_ROW.matcher(trimmed).find()) {
                StringBuilder sb = new StringBuilder();
                int startPage = currentPage;
                while (i < lines.length && TABLE_ROW.matcher(lines[i].trim()).find()) {
                    sb.append(lines[i]).append('\n');
                    i++;
                }
                // 若表后紧跟空行，保留一个换行
                blocks.add(new Block(BlockType.TABLE, sb.toString(), startPage));
                continue;
            }

            // 列表：连续列表行聚成一个列表块
            if (LIST_ROW.matcher(trimmed).find()) {
                StringBuilder sb = new StringBuilder();
                int startPage = currentPage;
                while (i < lines.length) {
                    String t = lines[i].trim();
                    if (t.isEmpty()) {
                        break;
                    }
                    if (LIST_ROW.matcher(t).find()) {
                        sb.append(lines[i]).append('\n');
                        i++;
                    } else if (HEADING.matcher(t).find() || TABLE_ROW.matcher(t).find() || FENCE_OPEN.matcher(t).find()) {
                        break;
                    } else if (t.startsWith(" ") && sb.length() > 0) {
                        // 续行缩进归属列表块
                        sb.append(lines[i]).append('\n');
                        i++;
                    } else {
                        break;
                    }
                }
                blocks.add(new Block(BlockType.LIST, sb.toString(), startPage));
                continue;
            }

            // 段落：连续非空、非特殊行
            StringBuilder sb = new StringBuilder();
            int startPage = currentPage;
            while (i < lines.length) {
                String t = lines[i].trim();
                if (t.isEmpty()) {
                    break;
                }
                if (HEADING.matcher(t).find() || TABLE_ROW.matcher(t).find() || FENCE_OPEN.matcher(t).find()
                        || LIST_ROW.matcher(t).find() || PAGE_MARKER.matcher(t).matches()) {
                    break;
                }
                sb.append(lines[i]).append('\n');
                i++;
            }
            blocks.add(new Block(BlockType.PARAGRAPH, sb.toString(), startPage));
        }
        return blocks;
    }

    private static int parseIntOr(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
