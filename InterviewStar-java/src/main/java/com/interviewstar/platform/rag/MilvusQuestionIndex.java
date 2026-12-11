package com.interviewstar.platform.rag;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.common.DataType;
import io.milvus.v2.common.IndexParam;
import io.milvus.v2.service.collection.request.AddFieldReq;
import io.milvus.v2.service.collection.request.CreateCollectionReq;
import io.milvus.v2.service.collection.request.DropCollectionReq;
import io.milvus.v2.service.collection.request.HasCollectionReq;
import io.milvus.v2.service.collection.request.LoadCollectionReq;
import io.milvus.v2.service.vector.request.DeleteReq;
import io.milvus.v2.service.vector.request.SearchReq;
import io.milvus.v2.service.vector.request.UpsertReq;
import io.milvus.v2.service.vector.request.data.FloatVec;
import io.milvus.v2.service.vector.response.SearchResp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Component;

/**
 * Milvus 题目索引，复用旧分批向量化和结果解析主体，适配稳定主键、幂等 UPSERT 与权限元数据。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Slf4j
@Component
public class MilvusQuestionIndex {

    public static final String COLLECTION_NAME = "interview_questions";
    public static final int VECTOR_DIMENSION = 1024;
    private static final int BATCH_SIZE = 10;

    private final MilvusClientV2 milvusClient;
    private final EmbeddingModel embeddingModel;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 创建 Milvus 题目索引。
     *
     * @param milvusClient Milvus 客户端
     * @param embeddingModel 向量化模型
     */
    public MilvusQuestionIndex(MilvusClientV2 milvusClient, EmbeddingModel embeddingModel) {
        this.milvusClient = milvusClient;
        this.embeddingModel = embeddingModel;
    }

    /**
     * 使用 q_题目ID 稳定主键幂等写入完整题目与权限元数据。
     *
     * @param document 题目索引文档
     */
    public void upsert(QuestionIndexDocument document) {
        ensureCollection();
        upsertBatch(List.of(document));
    }

    /**
     * 按稳定主键删除题目，重复删除和集合尚未建立时均直接成功返回。
     *
     * @param questionId 题目 ID
     */
    public void delete(Long questionId) {
        if (!collectionExists()) {
            return;
        }
        milvusClient.delete(DeleteReq.builder()
                .collectionName(COLLECTION_NAME)
                .filter("id == \"q_" + questionId + "\"")
                .build());
    }

    /**
     * 以 MySQL 当前文档集合重建 Milvus 集合并分批写入。
     *
     * @param documents 当前有效文档
     */
    public void replaceAll(List<QuestionIndexDocument> documents) {
        if (collectionExists()) {
            milvusClient.dropCollection(DropCollectionReq.builder().collectionName(COLLECTION_NAME).build());
        }
        createCollection();
        if (documents != null) {
            for (int start = 0; start < documents.size(); start += BATCH_SIZE) {
                int end = Math.min(start + BATCH_SIZE, documents.size());
                upsertBatch(documents.subList(start, end));
            }
        }
        milvusClient.loadCollection(LoadCollectionReq.builder().collectionName(COLLECTION_NAME).build());
    }

    /**
     * 在 Milvus 层限制官方公开题、当前用户个人题和指定题库范围后执行向量召回。
     *
     * @param userId 当前用户 ID
     * @param bankIds 指定题库范围，空集合表示不额外限制
     * @param query 查询文本
     * @param topK 返回条数
     * @return 向量召回文档
     */
    public List<QuestionIndexDocument> search(Long userId, List<Long> bankIds, String query, int topK) {
        if (!collectionExists()) {
            return List.of();
        }
        int limit = topK > 0 ? topK : 10;
        float[] queryVector = embeddingModel.embed(query);
        SearchResp response = milvusClient.search(SearchReq.builder()
                .collectionName(COLLECTION_NAME)
                .data(Collections.singletonList(new FloatVec(toFloatList(queryVector))))
                .annsField("vector")
                .filter(permissionFilter(userId, bankIds))
                .topK(limit)
                .outputFields(Arrays.asList("id", "content", "metadata"))
                .build());
        return parseSearchResults(response);
    }

    /**
     * 确保集合存在，初始化失败向调用方抛出以触发 outbox 重试。
     */
    private void ensureCollection() {
        if (!collectionExists()) {
            createCollection();
            milvusClient.loadCollection(LoadCollectionReq.builder().collectionName(COLLECTION_NAME).build());
        }
    }

    /**
     * 查询集合是否存在。
     *
     * @return 存在返回 true
     */
    private boolean collectionExists() {
        return milvusClient.hasCollection(HasCollectionReq.builder().collectionName(COLLECTION_NAME).build());
    }

    /**
     * 按旧 AUTOINDEX/COSINE 配置创建包含权限字段的新题目集合。
     */
    private void createCollection() {
        CreateCollectionReq.CollectionSchema schema = CreateCollectionReq.CollectionSchema.builder().build();
        schema.addField(AddFieldReq.builder().fieldName("id").dataType(DataType.VarChar)
                .maxLength(256).isPrimaryKey(true).build());
        schema.addField(AddFieldReq.builder().fieldName("content").dataType(DataType.VarChar)
                .maxLength(65535).build());
        schema.addField(AddFieldReq.builder().fieldName("vector").dataType(DataType.FloatVector)
                .dimension(VECTOR_DIMENSION).build());
        schema.addField(AddFieldReq.builder().fieldName("metadata").dataType(DataType.JSON).build());
        schema.addField(AddFieldReq.builder().fieldName("owner_type").dataType(DataType.VarChar)
                .maxLength(16).build());
        schema.addField(AddFieldReq.builder().fieldName("owner_id").dataType(DataType.VarChar)
                .maxLength(64).build());
        schema.addField(AddFieldReq.builder().fieldName("visibility").dataType(DataType.VarChar)
                .maxLength(16).build());
        schema.addField(AddFieldReq.builder().fieldName("bank_ids").dataType(DataType.JSON).build());
        schema.addField(AddFieldReq.builder().fieldName("content_hash").dataType(DataType.VarChar)
                .maxLength(64).build());
        IndexParam vectorIndex = IndexParam.builder()
                .fieldName("vector")
                .indexType(IndexParam.IndexType.AUTOINDEX)
                .metricType(IndexParam.MetricType.COSINE)
                .build();
        milvusClient.createCollection(CreateCollectionReq.builder()
                .collectionName(COLLECTION_NAME)
                .collectionSchema(schema)
                .indexParams(List.of(vectorIndex))
                .build());
    }

    /**
     * 复用旧逐条 Embedding、分批写入流程，将 insert 改为幂等 upsert。
     *
     * @param batch 当前批次
     */
    private void upsertBatch(List<QuestionIndexDocument> batch) {
        List<JsonObject> data = new ArrayList<>(batch.size());
        for (QuestionIndexDocument document : batch) {
            float[] vector = embeddingModel.embed(indexText(document));
            JsonObject row = new JsonObject();
            row.addProperty("id", document.getId());
            row.addProperty("content", document.getContent());
            row.add("vector", toJsonArray(vector));
            row.add("metadata", metadata(document));
            row.addProperty("owner_type", document.getOwnerType());
            row.addProperty("owner_id", document.getOwnerId() == null ? "" : String.valueOf(document.getOwnerId()));
            row.addProperty("visibility", document.getVisibility());
            row.add("bank_ids", longArray(document.getBankIds()));
            row.addProperty("content_hash", document.getContentHash());
            data.add(row);
        }
        milvusClient.upsert(UpsertReq.builder().collectionName(COLLECTION_NAME).data(data).build());
    }

    /**
     * 构造完整 JSON 元数据，保留题目来源和权限复核所需字段。
     *
     * @param document 题目文档
     * @return JSON 元数据
     */
    private JsonObject metadata(QuestionIndexDocument document) {
        JsonObject metadata = new JsonObject();
        metadata.addProperty("question_id", document.getQuestionId());
        metadata.addProperty("title", document.getTitle());
        metadata.addProperty("answer", document.getAnswer());
        metadata.addProperty("question_type", document.getQuestionType());
        metadata.addProperty("difficulty", document.getDifficulty());
        metadata.add("tags", stringArray(document.getTags()));
        metadata.add("skills", stringArray(document.getSkills()));
        metadata.addProperty("owner_type", document.getOwnerType());
        if (document.getOwnerId() != null) {
            metadata.addProperty("owner_id", document.getOwnerId());
        }
        metadata.addProperty("visibility", document.getVisibility());
        metadata.add("bank_ids", longArray(document.getBankIds()));
        metadata.addProperty("content_hash", document.getContentHash());
        return metadata;
    }

    /**
     * 组合旧题目正文与参考答案作为向量输入，空答案不伪造文本。
     *
     * @param document 题目文档
     * @return 向量输入文本
     */
    private String indexText(QuestionIndexDocument document) {
        String title = document.getTitle() == null ? "" : document.getTitle();
        String content = document.getContent() == null ? "" : document.getContent();
        String answer = document.getAnswer() == null || document.getAnswer().isBlank()
                ? "" : "\n参考答案：" + document.getAnswer();
        return title + "\n" + content + answer;
    }

    /**
     * 构造仅含数字参数的安全权限过滤表达式。
     *
     * @param userId 用户 ID
     * @param bankIds 题库范围
     * @return Milvus 过滤表达式
     */
    private String permissionFilter(Long userId, List<Long> bankIds) {
        StringBuilder filter = new StringBuilder("((owner_type == \"SYSTEM\" && visibility == \"PUBLIC\")");
        if (userId != null) {
            filter.append(" || (owner_type == \"USER\" && owner_id == \"").append(userId).append("\")");
        }
        filter.append(")");
        if (bankIds != null && !bankIds.isEmpty()) {
            String bankFilter = bankIds.stream().distinct()
                    .map(id -> "json_contains(bank_ids, " + id + ")")
                    .collect(Collectors.joining(" || "));
            filter.append(" && (").append(bankFilter).append(")");
        }
        return filter.toString();
    }

    /**
     * 复用旧检索结果解析逻辑并恢复完整权限元数据。
     *
     * @param response Milvus 响应
     * @return 索引文档列表
     */
    private List<QuestionIndexDocument> parseSearchResults(SearchResp response) {
        List<QuestionIndexDocument> results = new ArrayList<>();
        if (response.getSearchResults() == null || response.getSearchResults().isEmpty()) {
            return results;
        }
        for (List<SearchResp.SearchResult> resultList : response.getSearchResults()) {
            for (SearchResp.SearchResult result : resultList) {
                Map<String, Object> entity = result.getEntity();
                Map<String, Object> metadata = parseMetadata(entity.get("metadata"));
                results.add(QuestionIndexDocument.builder()
                        .id(String.valueOf(entity.getOrDefault("id", "")))
                        .questionId(longValue(metadata.get("question_id")))
                        .title(stringValue(metadata.get("title")))
                        .content(String.valueOf(entity.getOrDefault("content", "")))
                        .answer(stringValue(metadata.get("answer")))
                        .questionType(stringValue(metadata.get("question_type")))
                        .difficulty(stringValue(metadata.get("difficulty")))
                        .tags(stringList(metadata.get("tags")))
                        .skills(stringList(metadata.get("skills")))
                        .ownerType(stringValue(metadata.get("owner_type")))
                        .ownerId(longValue(metadata.get("owner_id")))
                        .visibility(stringValue(metadata.get("visibility")))
                        .bankIds(longList(metadata.get("bank_ids")))
                        .contentHash(stringValue(metadata.get("content_hash")))
                        .metadata(metadata)
                        .score(result.getScore())
                        .build());
            }
        }
        return results;
    }

    /**
     * 解析 Milvus 返回的 Map、JSON 字符串或 Gson JSON 元数据。
     *
     * @param value 原始元数据
     * @return Map 元数据
     */
    private Map<String, Object> parseMetadata(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> result = new HashMap<>();
            map.forEach((key, item) -> result.put(String.valueOf(key), item));
            return result;
        }
        if (value == null) {
            return new HashMap<>();
        }
        try {
            return objectMapper.readValue(value.toString(), new TypeReference<>() {
            });
        } catch (Exception exception) {
            throw new IllegalStateException("Milvus 题目元数据解析失败", exception);
        }
    }

    /**
     * 将 JSON 数组中的值转换为字符串。
     *
     * @param value 原始值
     * @return 字符串值
     */
    private String stringValue(Object value) {
        return value == null || "null".equals(String.valueOf(value)) ? null : String.valueOf(value);
    }

    /**
     * 将数字元数据转换为 Long。
     *
     * @param value 原始值
     * @return Long 值
     */
    private Long longValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        String text = String.valueOf(value);
        return text.isBlank() || "null".equals(text) ? null : Long.valueOf(text);
    }

    /**
     * 将元数据数组转换为字符串列表。
     *
     * @param value 原始值
     * @return 字符串列表
     */
    private List<String> stringList(Object value) {
        if (!(value instanceof List<?> values)) {
            return List.of();
        }
        return values.stream().map(this::stringValue).toList();
    }

    /**
     * 将元数据数组转换为 Long 列表。
     *
     * @param value 原始值
     * @return Long 列表
     */
    private List<Long> longList(Object value) {
        if (!(value instanceof List<?> values)) {
            return List.of();
        }
        return values.stream().map(this::longValue).toList();
    }

    /**
     * 创建字符串 JSON 数组。
     *
     * @param values 字符串列表
     * @return JSON 数组
     */
    private JsonArray stringArray(List<String> values) {
        JsonArray array = new JsonArray();
        if (values != null) {
            values.forEach(array::add);
        }
        return array;
    }

    /**
     * 创建 Long JSON 数组。
     *
     * @param values Long 列表
     * @return JSON 数组
     */
    private JsonArray longArray(List<Long> values) {
        JsonArray array = new JsonArray();
        if (values != null) {
            values.forEach(array::add);
        }
        return array;
    }

    /**
     * 将向量转换为 Gson 数组。
     *
     * @param vector 向量
     * @return JSON 数组
     */
    private JsonArray toJsonArray(float[] vector) {
        JsonArray array = new JsonArray();
        for (float value : vector) {
            array.add(value);
        }
        return array;
    }

    /**
     * 将向量转换为 Milvus SDK 列表。
     *
     * @param vector 向量
     * @return Float 列表
     */
    private List<Float> toFloatList(float[] vector) {
        List<Float> values = new ArrayList<>(vector.length);
        for (float value : vector) {
            values.add(value);
        }
        return values;
    }
}
