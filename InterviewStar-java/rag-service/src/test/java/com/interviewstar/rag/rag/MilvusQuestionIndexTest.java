package com.interviewstar.rag.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.gson.JsonObject;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.service.collection.request.HasCollectionReq;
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
    private MilvusQuestionIndex index;

    /**
     * 创建真实 Milvus 索引组件，仅替换外部客户端和向量化调用。
     */
    @BeforeEach
    void setUp() {
        client = mock(MilvusClientV2.class);
        embeddingModel = mock(EmbeddingModel.class);
        when(embeddingModel.embed(anyString())).thenReturn(new float[1024]);
        when(client.hasCollection(any(HasCollectionReq.class))).thenReturn(true);
        index = new MilvusQuestionIndex(client, embeddingModel);
    }

    /**
     * 验证 UPSERT 使用 q_题目ID 主键，并携带权限、题库和内容哈希元数据。
     */
    @Test
    void upsertUsesStableIdAndCompletePermissionMetadata() {
        QuestionIndexDocument document = QuestionIndexDocument.builder()
                .id("q_7")
                .questionId(7L)
                .title("title")
                .content("java content")
                .answer("answer")
                .questionType("BASIC")
                .difficulty("MEDIUM")
                .tags(List.of("java"))
                .skills(List.of("spring"))
                .ownerType("USER")
                .ownerId(42L)
                .visibility("PRIVATE")
                .bankIds(List.of(11L, 12L))
                .contentHash("a".repeat(64))
                .build();

        index.upsert(document);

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
     * 验证向量召回在 Milvus 层即限制官方、本人及指定题库范围并恢复返回元数据。
     */
    @Test
    void searchFiltersOwnershipAndBankIdsBeforeReturningDocuments() {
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

        List<QuestionIndexDocument> documents = index.search(42L, List.of(11L), "java", 5);

        ArgumentCaptor<SearchReq> captor = ArgumentCaptor.forClass(SearchReq.class);
        verify(client).search(captor.capture());
        assertThat(captor.getValue().getFilter()).contains("SYSTEM", "PUBLIC", "USER", "42", "11");
        assertThat(documents).hasSize(1);
        assertThat(documents.get(0).getQuestionId()).isEqualTo(7L);
        assertThat(documents.get(0).getBankIds()).containsExactly(11L);
    }
}
