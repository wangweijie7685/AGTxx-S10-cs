package com.agtxx.app.module.audit.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface AuditMapper {

    @Insert("INSERT INTO cs_audit (trace_id, channel, actor, action, path, result, detail, ts) "
            + "VALUES (#{traceId}, #{channel}, #{actor}, #{action}, #{path}, #{result}, #{detail}, #{ts})")
    int insert(@Param("traceId") String traceId, @Param("channel") String channel,
               @Param("actor") String actor, @Param("action") String action,
               @Param("path") String path, @Param("result") String result,
               @Param("detail") String detail, @Param("ts") long ts);

    @Select("SELECT id, trace_id AS traceId, channel, actor, action, path, result, detail, ts "
            + "FROM cs_audit WHERE (#{traceId} IS NULL OR trace_id=#{traceId}) "
            + "AND (#{action} IS NULL OR action=#{action}) ORDER BY id DESC LIMIT #{limit}")
    List<Map<String, Object>> selectRecent(@Param("traceId") String traceId,
                                           @Param("action") String action,
                                           @Param("limit") int limit);

    @Select("SELECT action, COUNT(*) AS cnt FROM cs_audit GROUP BY action ORDER BY cnt DESC")
    List<Map<String, Object>> countByAction();
}
