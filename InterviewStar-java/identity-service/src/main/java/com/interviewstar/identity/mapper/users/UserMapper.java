package com.interviewstar.identity.mapper.users;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.interviewstar.identity.model.entity.users.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 用户表数据访问接口，保留答案宇宙的 MyBatis-Plus 通用 CRUD 能力。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Mapper
public interface UserMapper extends BaseMapper<User> {

    /**
     * 在事务内锁定未删除用户，供会员续期和月度面试额度串行化使用。
     *
     * @param id 用户 ID
     * @return 已锁定用户，不存在时返回 null
     */
    @Select("""
            SELECT
                id, username AS userAccount, password_hash AS userPassword,
                nickname AS userName, avatar_url AS userAvatar, profile AS userProfile,
                role AS userRole, status, phone_number AS phoneNumber, email, grade,
                work_experience AS workExperience, expertise_direction AS expertiseDirection,
                member_expire_at AS memberExpireAt, created_at AS createdAt,
                updated_at AS updatedAt, deleted
            FROM users
            WHERE id = #{id} AND deleted = 0
            FOR UPDATE
            """)
    User selectByIdForUpdate(@Param("id") Long id);
}
