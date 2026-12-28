package com.agtxx.app.module.session.mapper;

import com.agtxx.app.module.session.entity.ChatSession;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SessionMapper extends BaseMapper<ChatSession> {

    /** 原子接单：只有仍处于 WAITING 的会话能被改成 ASSIGNED，影响行数=0 表示被别的坐席抢先 */
    @Update("UPDATE chat_session SET assigned_agent_id=#{agentId}, status='ASSIGNED', updated_at=NOW() "
            + "WHERE id=#{id} AND status='WAITING'")
    int claim(@Param("id") Long id, @Param("agentId") Long agentId);
}
