package com.interviewstar.platform.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.service.collection.request.HasCollectionReq;
import io.milvus.v2.service.vector.request.DeleteReq;
import io.milvus.v2.service.vector.request.SearchReq;
import io.milvus.v2.service.vector.request.UpsertReq;
import io.milvus.v2.service.vector.response.SearchResp;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.embedding.EmbeddingModel;

/**
 * Milvus 索引边界测试，验证稳定主键、权限过滤表达式及完整元数据映射。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
class MilvusQuestionIndexTest {

    private MilvusClientV2 client;
    private EmbeddingModel embeddingModel;
    private Object index;

    /**
     * 创建真实 Milvus 索引组件，仅替换外部客户端和向量化调用。
     *
     * @throws Exception 反射创建失败时抛出
     */
    @BeforeEach
    void setUp() throws Exception {
        client = mock(MilvusClientV2.class);
        embeddingModel = mock(EmbeddingModel.class);
        when(embeddingModel.embed(anyString())).thenReturn(new float[1024]);
        when(client.hasCollection(any(HasCollectionReq.class))).thenReturn(true);
        index = RagTestSupport.construct("MilvusQuestionIndex",
                new Class<?>[] {MilvusClientV2.class, EmbeddingModel.class}, client, embeddingModel);
    }

    /**
     * 验证 UPSERT 使用 q_题目ID 主键，并携带权限、题库和内容哈希元数据。
     */
    @Test
    void upsertUsesStableIdAndCompletePermissionMetadata() throws Exception {
        Object document = RagTestSupport.document(7, "USER", 42L, List.of(11L, 12L), "java content");
        RagTestSupport.call(index, "upsert", new Class<?>[] {RagTestSupport.required("QuestionIndexDocument")}, document);

        ArgumentCaptor<UpsertReq> captor = ArgumentCaptor.forClass(UpsertReq.class);
        verify(client).upsert(captor.capture());
        JsonObject row = captor.getValue().getData().get(0);
        assertThat(row.get("id").getAsString()).isEqualTo("q_7");
        JsonObject metadata = row.getAsJsonObject("metadata");
        assertThat(metadata.get("question_id").getAsLong()).isEqualTo(7L);
        assertThat(metadata.get("owner_type").getAsString()).isEqualTo("USER");
        assertThat(metadata.get("owner_id").getAsLong()).isEqualTo(42L);
        assertThat(metadata.get("visibility").getAsString()).isEqualTo("PRIVATE");
        assertThat(metadata.getAsJsonArray("bank_ids").asList().stream()
                .map(element -> element.getAsLong())).containsExactly(11L, 12L);
        assertThat(metadata.get("content_hash").getAsString()).hasSize(64);
    }

    /**
     * 验证 outbox 在集合尚不存在时创建并加载集合，避免后续检索报未加载错误。
     */
    @Test
    void upsertCreatesAndLoadsMissingCollection() throws Exception {
        when(client.hasCollection(any(HasCollectionReq.class))).thenReturn(false);
        Object document = RagTestSupport.document(7, "SYSTEM", null, List.of(10L), "java content");

        RagTestSupport.call(index, "upsert", new Class<?>[] {RagTestSupport.required("QuestionIndexDocument")}, document);

        verify(client).createCollection(any());
        verify(client).loadCollection(any());
    }

    /**
     * 验证删除只针对稳定题目主键，可重复执行而不依赖用户或文件名。
     */
    @Test
    void deleteUsesStableQuestionPrimaryKey() throws Exception {
        RagTestSupport.call(index, "delete", new Class<?>[] {Long.class}, 7L);

        ArgumentCaptor<DeleteReq> captor = ArgumentCaptor.forClass(DeleteReq.class);
        verify(client).delete(captor.capture());
        assertThat(captor.getValue().getFilter()).contains("q_7");
    }

    /**
     * 验证向量召回在 Milvus 层即限制官方/本人范围及指定题库，并解析返回元数据。
     */
    @Test
    void searchFiltersOwnershipAndBankIdsBeforeReturningDocuments() throws Exception {
        SearchResp response = mock(SearchResp.class);
        SearchResp.SearchResult result = mock(SearchResp.SearchResult.class);
        when(response.getSearchResults()).thenReturn(List.of(List.of(result)));
        when(result.getScore()).thenReturn(0.8F);
        when(result.getEntity()).thenReturn(Map.of(
                "id", "q_7",
                "content", "java content",
                "metadata", new com.google.gson.Gson().toJson(Map.of(
                        "question_id", 7,
                        "owner_type", "USER",
                        "owner_id", 42,
                        "visibility", "PRIVATE",
                        "bank_ids", List.of(11),
                        "content_hash", "a".repeat(64)))));
        when(client.search(any(SearchReq.class))).thenReturn(response);

        List<?> documents = (List<?>) RagTestSupport.call(index, "search",
                new Class<?>[] {Long.class, List.class, String.class, int.class}, 42L, List.of(11L), "java", 5);

        ArgumentCaptor<SearchReq> captor = ArgumentCaptor.forClass(SearchReq.class);
        verify(client).search(captor.capture());
        assertThat(captor.getValue().getFilter()).contains("SYSTEM", "PUBLIC", "USER", "42", "11");
        assertThat(documents).hasSize(1);
        assertThat(RagTestSupport.questionId(documents.get(0))).isEqualTo(7L);
    }
}
