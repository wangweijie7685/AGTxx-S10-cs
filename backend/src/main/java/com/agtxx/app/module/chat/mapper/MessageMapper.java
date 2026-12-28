package com.agtxx.app.module.chat.mapper;

import com.agtxx.app.module.chat.entity.ChatMessage;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface MessageMapper extends BaseMapper<ChatMessage> {

    @Select("SELECT COALESCE(MAX(seq),0) FROM chat_message WHERE session_id=#{sessionId}")
    int maxSeq(@Param("sessionId") Long sessionId);

    /** 游标分页：按 seq 升序取 seq > afterSeq 的至多 limit 条（走唯一键 uk_msg_session_seq 的范围扫描） */
    @Select("SELECT id, session_id, seq, sender_type, sender_id, sender_name, content, content_type, trace_id, created_at "
            + "FROM chat_message WHERE session_id=#{sessionId} AND seq > #{afterSeq} ORDER BY seq ASC LIMIT #{limit}")
    List<ChatMessage> pageAfter(@Param("sessionId") Long sessionId,
                                @Param("afterSeq") long afterSeq,
                                @Param("limit") int limit);
}
