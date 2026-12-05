package com.classfit.vo;

import lombok.Data;

import java.util.List;

@Data
public class SubscribeVO {
    private List<String> subscribed;
    private List<String> rejected;
}
