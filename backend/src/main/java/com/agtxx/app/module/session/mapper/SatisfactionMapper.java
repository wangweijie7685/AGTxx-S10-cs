package com.agtxx.app.module.session.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Map;

@Mapper
public interface SatisfactionMapper {

    @Select("SELECT id, session_id AS sessionId, score, comment, created_by AS createdBy, created_at AS createdAt "
            + "FROM satisfaction WHERE session_id=#{sessionId} LIMIT 1")
    Map<String, Object> findBySession(@Param("sessionId") Long sessionId);

    @Insert("INSERT INTO satisfaction (session_id, score, comment, created_by) "
            + "VALUES (#{sessionId}, #{score}, #{comment}, #{createdBy})")
    int insert(@Param("sessionId") Long sessionId, @Param("score") int score,
               @Param("comment") String comment, @Param("createdBy") String createdBy);

    @Update("UPDATE satisfaction SET score=#{score}, comment=#{comment} WHERE id=#{id}")
    int updateById(@Param("id") Long id, @Param("score") int score, @Param("comment") String comment);
}
