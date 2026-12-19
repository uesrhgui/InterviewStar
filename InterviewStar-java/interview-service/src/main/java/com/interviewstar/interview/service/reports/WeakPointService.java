package com.interviewstar.interview.service.reports;

import com.interviewstar.interview.model.vo.reports.UserWeakPointVO;
import java.util.List;

/**
 * 长期薄弱点服务，负责面试后的低分累计、高分移除和近期主题查询。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
public interface WeakPointService {

    /**
     * 按本次得分更新用户主题：低于 60 新增或累计，达到 80 逻辑删除。
     *
     * @param userId 用户 ID
     * @param topic 主题
     * @param score 本次得分
     */
    void record(Long userId, String topic, double score);

    /**
     * 查询当前用户最近 30 天的薄弱点。
     *
     * @param userId 用户 ID
     * @return 薄弱点列表
     */
    List<UserWeakPointVO> listMine(Long userId);
}
