package com.interviewstar.platform.common.request;

import java.io.Serializable;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class DeleteRequest implements Serializable {

    private Long id;
}
