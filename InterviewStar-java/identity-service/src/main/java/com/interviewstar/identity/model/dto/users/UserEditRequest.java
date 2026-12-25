package com.interviewstar.identity.model.dto.users;

import java.io.Serializable;
import lombok.Data;

/**
 * 用户编辑个人资料请求。
 *
 * @author juntroy
 * 了解我：www.junnote.cn
 */
@Data
public class UserEditRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private String phoneNumber;

    private String email;

    private String grade;

    private String workExperience;

    private String expertiseDirection;

    private String userName;

    private String userAvatar;

    private String userProfile;
}
