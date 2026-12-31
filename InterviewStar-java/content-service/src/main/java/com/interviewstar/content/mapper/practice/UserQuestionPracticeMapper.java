package com.interviewstar.content.mapper.practice;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.interviewstar.content.model.entity.practice.PracticeCollectionRow;
import com.interviewstar.content.model.entity.practice.UserQuestionPractice;
import com.interviewstar.content.model.vo.practice.PracticeSummaryVO;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 用户题目练习状态 Mapper，提供与 question 表关联的可见性过滤汇总与收藏/错题分页查询。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface UserQuestionPracticeMapper extends BaseMapper<UserQuestionPractice> {

    String QUESTION_VISIBILITY_SQL = """
            q.deleted = 0
            AND (
                #{isAdmin} = true
                OR (q.owner_type = 'USER' AND q.owner_id = #{userId})
                OR (
                    q.owner_type = 'SYSTEM'
                    AND (
                        NOT EXISTS (
                            SELECT 1
                            FROM question_bank_question qbq_all
                            WHERE qbq_all.question_id = q.id
                        )
                        OR EXISTS (
                            SELECT 1
                            FROM question_bank_question qbq_pub
                            INNER JOIN question_bank qb_pub
                                ON qb_pub.id = qbq_pub.question_bank_id
                               AND qb_pub.deleted = 0
                            WHERE qbq_pub.question_id = q.id
                              AND qb_pub.owner_type = 'SYSTEM'
                              AND qb_pub.visibility = 'PUBLIC'
                              AND qb_pub.status = 'READY'
                        )
                    )
                )
            )
            """;

    /**
     * 统计当前用户在全部可见且未删除题目上的掌握度、收藏、错题与笔记数量。
     *
     * @param userId 当前登录用户 ID
     * @param isAdmin 是否管理员
     * @return 全局刷题统计视图
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Select("""
            SELECT
                COALESCE(SUM(CASE WHEN uqp.mastery = 'MASTERED' THEN 1 ELSE 0 END), 0) AS masteredCount,
                COALESCE(SUM(CASE WHEN uqp.mastery = 'FUZZY' THEN 1 ELSE 0 END), 0) AS fuzzyCount,
                COALESCE(SUM(CASE WHEN uqp.mastery = 'REVIEW' THEN 1 ELSE 0 END), 0) AS reviewCount,
                COALESCE(SUM(CASE WHEN uqp.favorited = 1 THEN 1 ELSE 0 END), 0) AS favoriteCount,
                COALESCE(SUM(CASE WHEN uqp.mistake = 1 THEN 1 ELSE 0 END), 0) AS mistakeCount,
                COALESCE(SUM(CASE WHEN uqp.note_content IS NOT NULL AND TRIM(uqp.note_content) <> '' THEN 1 ELSE 0 END), 0) AS noteCount
            FROM user_question_practice uqp
            INNER JOIN question q ON q.id = uqp.question_id
            WHERE uqp.user_id = #{userId}
              AND
            """ + QUESTION_VISIBILITY_SQL)
    PracticeSummaryVO selectVisibleSummary(@Param("userId") Long userId, @Param("isAdmin") boolean isAdmin);

    /**
     * 批量查询当前用户在指定可见题目集合上的练习记录。
     *
     * @param userId 当前登录用户 ID
     * @param isAdmin 是否管理员
     * @param questionIds 题目 ID 列表（非空）
     * @return 可见题目的练习状态实体列表
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Select("""
            <script>
            SELECT uqp.*
            FROM user_question_practice uqp
            INNER JOIN question q ON q.id = uqp.question_id
            WHERE uqp.user_id = #{userId}
              AND uqp.question_id IN
              <foreach collection="questionIds" item="qid" open="(" separator="," close=")">
                #{qid}
              </foreach>
              AND
            """ + QUESTION_VISIBILITY_SQL + """
            </script>
            """)
    List<UserQuestionPractice> selectVisibleByQuestionIds(
            @Param("userId") Long userId,
            @Param("isAdmin") boolean isAdmin,
            @Param("questionIds") List<Long> questionIds);

    /**
     * 分页查询当前用户的收藏夹或错题本条目，自动关联未删除且对当前用户可见的题目元数据。
     *
     * @param page 分页参数
     * @param userId 当前登录用户 ID
     * @param isAdmin 是否管理员
     * @param favoriteOnly 为 true 时查收藏夹，为 false 时查错题本
     * @param keyword 可选题目标题模糊搜索词（已转小写）
     * @return 收藏或错题投影分页
     * @author juntroy
     * 了解我：www.junnote.cn
     */
    @Select("""
            <script>
            SELECT
                q.id AS questionId,
                q.title AS title,
                q.difficulty AS difficulty,
                q.question_type AS questionType,
                q.tags_json AS tagsJson,
                q.member_only AS memberOnly,
                q.owner_type AS ownerType,
                q.owner_id AS ownerId,
                uqp.favorited AS favorited,
                uqp.mistake AS mistake,
                uqp.mastery AS mastery,
                CASE WHEN uqp.note_content IS NOT NULL AND TRIM(uqp.note_content) &lt;&gt; '' THEN 1 ELSE 0 END AS hasNote,
                uqp.updated_at AS updatedAt
            FROM user_question_practice uqp
            INNER JOIN question q ON q.id = uqp.question_id
            WHERE uqp.user_id = #{userId}
              <choose>
                <when test="favoriteOnly">
                  AND uqp.favorited = 1
                </when>
                <otherwise>
                  AND uqp.mistake = 1
                </otherwise>
              </choose>
              <if test="keyword != null and keyword != ''">
                AND LOWER(q.title) LIKE CONCAT('%', #{keyword}, '%')
              </if>
              AND
            """ + QUESTION_VISIBILITY_SQL + """
            ORDER BY uqp.updated_at DESC, uqp.id DESC
            </script>
            """)
    IPage<PracticeCollectionRow> selectCollectionPage(
            Page<PracticeCollectionRow> page,
            @Param("userId") Long userId,
            @Param("isAdmin") boolean isAdmin,
            @Param("favoriteOnly") boolean favoriteOnly,
            @Param("keyword") String keyword);
}
