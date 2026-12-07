package com.classfit.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface KnowledgeChunkMapper {
    record Chunk(long id, long docId, int number, String content, String hash, int tokenCount,
                 String vectorKey, String model) {}

    @Select("SELECT vector_key FROM knowledge_chunk WHERE doc_id = #{id} AND deleted = 0")
    List<String> activeVectorKeys(long id);

    @Update("UPDATE knowledge_chunk SET deleted = 1 WHERE doc_id = #{id} AND deleted = 0")
    int retire(long id);

    @Insert("""
            <script>
            INSERT INTO knowledge_chunk
                (id, doc_id, chunk_index, content, content_hash, token_count, vector_key, embedding_model)
            VALUES
            <foreach collection="chunks" item="c" separator=",">
                (#{c.id}, #{c.docId}, #{c.number}, #{c.content}, #{c.hash}, #{c.tokenCount}, #{c.vectorKey}, #{c.model})
            </foreach>
            </script>
            """)
    int insertBatch(@Param("chunks") List<Chunk> chunks);

}
