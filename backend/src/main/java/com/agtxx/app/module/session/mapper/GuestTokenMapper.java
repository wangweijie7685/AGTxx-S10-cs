package com.agtxx.app.module.session.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface GuestTokenMapper {

    @Insert("INSERT INTO guest_token (session_id, token_hash, issued_at, expire_at) "
            + "VALUES (#{sessionId}, #{tokenHash}, NOW(), #{expireAt})")
    int insert(@Param("sessionId") Long sessionId, @Param("tokenHash") String tokenHash,
               @Param("expireAt") java.time.LocalDateTime expireAt);

    @Select("SELECT session_id FROM guest_token WHERE token_hash=#{tokenHash} AND expire_at > NOW() LIMIT 1")
    Long findSessionByHash(@Param("tokenHash") String tokenHash);

    @Select("SELECT COUNT(*) FROM guest_token WHERE session_id=#{sessionId}")
    int countBySession(@Param("sessionId") Long sessionId);

    @Update("UPDATE guest_token SET expire_at=NOW() WHERE session_id=#{sessionId}")
    int revokeBySession(@Param("sessionId") Long sessionId);
}
