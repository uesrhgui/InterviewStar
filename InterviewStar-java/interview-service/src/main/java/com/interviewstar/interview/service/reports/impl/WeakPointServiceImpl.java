package com.interviewstar.interview.service.reports.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.interviewstar.interview.mapper.reports.UserWeakPointMapper;
import com.interviewstar.interview.model.entity.reports.UserWeakPoint;
import com.interviewstar.interview.model.vo.reports.UserWeakPointVO;
import com.interviewstar.interview.service.reports.WeakPointService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 薄弱点 MySQL 服务实现，保留旧低分累计和高分移除规则并增加 30 天查询边界。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Service
@RequiredArgsConstructor
public class WeakPointServiceImpl implements WeakPointService {

    private final UserWeakPointMapper weakPointMapper;

    /**
     * 更新当前用户主题分数，60 至 79 分不改变薄弱点状态。
     *
     * @param userId 用户 ID
     * @param topic 主题
     * @param score 本次得分
     */
    @Override
    public void record(Long userId, String topic, double score) {
        if (topic == null || topic.isBlank()) {
            return;
        }
        UserWeakPoint existing = weakPointMapper.selectOne(new QueryWrapper<UserWeakPoint>()
                .eq("user_id", userId).eq("topic", topic).last("LIMIT 1"));
        if (score >= 80) {
            if (existing != null) {
                weakPointMapper.deleteById(existing.getId());
            }
            return;
        }
        if (score < 60) {
            LocalDateTime now = LocalDateTime.now();
            if (existing == null) {
                UserWeakPoint point = new UserWeakPoint();
                point.setUserId(userId);
                point.setTopic(topic);
                point.setLatestScore(BigDecimal.valueOf(score));
                point.setHitCount(1);
                point.setWrongCount(1);
                point.setLastSeen(now);
                weakPointMapper.insert(point);
            } else {
                existing.setLatestScore(BigDecimal.valueOf(score));
                existing.setHitCount(existing.getHitCount() + 1);
                existing.setWrongCount(existing.getWrongCount() + 1);
                existing.setLastSeen(now);
                weakPointMapper.updateById(existing);
            }
        }
    }

    /**
     * 查询最近 30 天当前用户薄弱点并按分数升序排列。
     *
     * @param userId 用户 ID
     * @return 薄弱点视图
     */
    @Override
    public List<UserWeakPointVO> listMine(Long userId) {
        return weakPointMapper.selectList(new QueryWrapper<UserWeakPoint>()
                        .eq("user_id", userId)
                        .ge("last_seen", LocalDateTime.now().minusDays(30))
                        .orderByAsc("latest_score"))
                .stream().map(point -> {
                    UserWeakPointVO view = new UserWeakPointVO();
                    view.setId(point.getId());
                    view.setTopic(point.getTopic());
                    view.setLatestScore(point.getLatestScore());
                    view.setHitCount(point.getHitCount());
                    view.setWrongCount(point.getWrongCount());
                    view.setLastSeen(point.getLastSeen());
                    return view;
                }).toList();
    }
}
