package com.agtxx.app.module.session.mapper;

import com.agtxx.app.module.session.entity.ChatParticipant;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ParticipantMapper extends BaseMapper<ChatParticipant> {
}
