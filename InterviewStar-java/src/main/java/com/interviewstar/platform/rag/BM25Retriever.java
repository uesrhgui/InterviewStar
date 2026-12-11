package com.interviewstar.platform.rag;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * BM25 关键词检索器，保留 InterviewAgent 的倒排索引、分词和 k1=1.5、b=0.75 评分主体。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public class BM25Retriever {

    private List<QuestionIndexDocument> documents = new ArrayList<>();
    private Map<String, List<DocTF>> index = new HashMap<>();
    private int[] docLen;
    private double avgDL;
    private final int topK;
    private final double k1 = 1.5;
    private final double b = 0.75;

    /**
     * 创建指定默认召回条数的 BM25 检索器。
     *
     * @param topK 默认召回条数，非正数时回退为 10
     */
    public BM25Retriever(int topK) {
        this.topK = topK > 0 ? topK : 10;
    }

    /**
     * 获取当前文档快照，避免调用方直接修改索引内部集合。
     *
     * @return 文档列表快照
     */
    public synchronized List<QuestionIndexDocument> getDocuments() {
        return new ArrayList<>(documents);
    }

    /**
     * 构建 BM25 倒排索引。
     *
     * @param docs 待索引文档
     */
    public synchronized void indexDocuments(List<QuestionIndexDocument> docs) {
        this.documents = new ArrayList<>(docs);
        this.index = new HashMap<>();
        this.docLen = new int[docs.size()];

        int totalLen = 0;
        for (int i = 0; i < docs.size(); i++) {
            List<String> tokens = tokenize(indexText(docs.get(i)));
            docLen[i] = tokens.size();
            totalLen += tokens.size();

            Map<String, Integer> tfMap = new HashMap<>();
            for (String token : tokens) {
                tfMap.merge(token, 1, Integer::sum);
            }
            for (Map.Entry<String, Integer> entry : tfMap.entrySet()) {
                index.computeIfAbsent(entry.getKey(), key -> new ArrayList<>())
                        .add(new DocTF(i, entry.getValue()));
            }
        }
        avgDL = docs.isEmpty() ? 0 : (double) totalLen / docs.size();
    }

    /**
     * 按旧 BM25 公式检索并返回带有关键词分数的文档副本。
     *
     * @param query 查询文本
     * @return 按分数降序排列的文档
     */
    public synchronized List<QuestionIndexDocument> retrieve(String query) {
        if (documents.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> queryTokens = tokenize(query);
        int size = documents.size();
        double[] scores = new double[size];
        for (String term : queryTokens) {
            List<DocTF> postings = index.get(term);
            if (postings == null) {
                continue;
            }
            double df = postings.size();
            double idf = Math.log((size - df + 0.5) / (df + 0.5) + 1);
            for (DocTF posting : postings) {
                double tf = posting.tf;
                double dl = docLen[posting.docIdx];
                double score = idf * (tf * (k1 + 1)) / (tf + k1 * (1 - b + b * dl / avgDL));
                scores[posting.docIdx] += score;
            }
        }

        List<Integer> ranked = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            if (scores[i] > 0) {
                ranked.add(i);
            }
        }
        ranked.sort((left, right) -> Double.compare(scores[right], scores[left]));
        int limit = Math.min(topK, ranked.size());
        List<QuestionIndexDocument> results = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            int documentIndex = ranked.get(i);
            QuestionIndexDocument document = documents.get(documentIndex);
            Map<String, Object> metadata = document.getMetadata() == null
                    ? new HashMap<>() : new HashMap<>(document.getMetadata());
            metadata.put("_bm25_score", scores[documentIndex]);
            QuestionIndexDocument copy = document.toBuilder()
                    .metadata(metadata)
                    .score((float) scores[documentIndex])
                    .build();
            results.add(copy);
        }
        return results;
    }

    /**
     * 追加文档并按旧实现重建倒排索引。
     *
     * @param newDocs 新增文档
     */
    public synchronized void appendDocuments(List<QuestionIndexDocument> newDocs) {
        documents.addAll(newDocs);
        indexDocuments(documents);
    }

    /**
     * 保留旧题库文档输入范围，将标题、正文和可空参考答案共同纳入关键词索引。
     *
     * @param document 题目文档
     * @return 关键词索引文本
     */
    private String indexText(QuestionIndexDocument document) {
        String title = document.getTitle() == null ? "" : document.getTitle();
        String content = document.getContent() == null ? "" : document.getContent();
        String answer = document.getAnswer() == null ? "" : "\n参考答案：" + document.getAnswer();
        return title + "\n" + content + answer;
    }

    /**
     * 按旧规则将常见中英文标点替换为空格并转小写分词。
     *
     * @param text 原始文本
     * @return 分词结果
     */
    static List<String> tokenize(String text) {
        if (text == null) {
            return List.of();
        }
        String replaced = text.toLowerCase()
                .replace('，', ' ').replace('。', ' ').replace('、', ' ')
                .replace('：', ' ').replace('；', ' ').replace('？', ' ')
                .replace('！', ' ').replace('（', ' ').replace('）', ' ')
                .replace(',', ' ').replace('.', ' ').replace(':', ' ')
                .replace(';', ' ').replace('?', ' ').replace('!', ' ')
                .replace('(', ' ').replace(')', ' ')
                .replace('\n', ' ').replace('\t', ' ').replace('\r', ' ');
        return Arrays.stream(replaced.split("\\s+"))
                .filter(token -> !token.isEmpty())
                .collect(Collectors.toList());
    }

    /**
     * 倒排列表中的文档词频记录。
     *
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    private static class DocTF {
        private final int docIdx;
        private final int tf;

        /**
         * 创建词频记录。
         *
         * @param docIdx 文档下标
         * @param tf 词频
         */
        DocTF(int docIdx, int tf) {
            this.docIdx = docIdx;
            this.tf = tf;
        }
    }
}
