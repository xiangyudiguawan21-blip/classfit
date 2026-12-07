package com.classfit.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.dto.AdminKnowledgeDTO.Query;
import com.classfit.entity.KnowledgeDoc;
import com.classfit.vo.AdminKnowledgeVO.KnowledgeRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface KnowledgeMapper extends BaseMapper<KnowledgeDoc> {
    @Select("""
            <script>
            SELECT CAST(id AS CHAR) AS id, title, source, category, summary, chunk_count, publish_status,
                   index_status, index_fail_reason, create_time, publish_time
            FROM knowledge_doc WHERE deleted = 0
            <if test="keyword != null">AND (title LIKE #{keyword} ESCAPE '!' OR summary LIKE #{keyword} ESCAPE '!')</if>
            <if test="query.category != null and !query.category.isBlank()">AND category = #{query.category}</if>
            <if test="query.publishStatus != null">AND publish_status = #{query.publishStatus}</if>
            <if test="query.indexStatus != null">AND index_status = #{query.indexStatus}</if>
            ORDER BY create_time DESC, id DESC
            </script>
            """)
    IPage<KnowledgeRow> list(Page<KnowledgeRow> page, @Param("query") Query query, @Param("keyword") String keyword);

    @Select("""
            SELECT * FROM knowledge_doc
            WHERE deleted = 0 AND index_task_id IS NOT NULL AND index_status IN (0, 1)
              AND (index_lease_until IS NULL OR index_lease_until <= #{now})
            ORDER BY update_time, id LIMIT 1 FOR UPDATE SKIP LOCKED
            """)
    KnowledgeDoc nextTask(@Param("now") LocalDateTime now);

    @Update("""
            UPDATE knowledge_doc SET index_lease_until = #{until}
            WHERE id = #{id} AND deleted = 0 AND index_status = 1 AND index_lease_token = #{token}
            """)
    int extendLease(@Param("id") long id, @Param("token") String token, @Param("until") LocalDateTime until);
}
