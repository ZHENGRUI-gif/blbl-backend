package com.teriteri.backend.pojo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 视频排行榜条目 DTO，对应一行 MapReduce 输出的数据。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class VideoRank {

    // 视频ID
    private Integer vid;
    // 播放总数
    private Integer play;
    // 点赞总数
    private Integer love;
    // 点踩总数
    private Integer unlove;
    // 投币总数
    private Integer coin;
    // 收藏总数
    private Integer collect;
    // 综合得分
    private Double score;
}


