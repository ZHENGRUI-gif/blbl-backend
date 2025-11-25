package com.teriteri.backend.controller;

import com.teriteri.backend.pojo.CustomResponse;
import com.teriteri.backend.pojo.VideoRank;
import com.teriteri.backend.service.video.VideoService;
import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.fs.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 视频排行榜接口：
 * 直接从虚拟机 Hadoop 集群的 HDFS 中读取 MapReduce 的输出结果，返回给小程序端。
 *
 * MapReduce 输出每一行格式：
 *   vid \t playSum \t loveSum \t unloveSum \t coinSum \t collectSum \t score
 *
 * 使用方式：
 *   GET /video/rank?limit=20
 */
@RestController
public class VideoRankController {

    @Autowired
    private VideoService videoService;

    /**
     * NameNode 地址，默认使用你的 Hadoop 集群地址。
     * 可在 application.yml 中通过 hadoop.fs-defaultFS 覆盖。
     *
     * hadoop:
     *   fs-defaultFS: hdfs://192.168.10.15:9000
     */
    @Value("${hadoop.fs-defaultFS:hdfs://192.168.10.15:9000}")
    private String fsDefaultFS;

    /**
     * MapReduce 输出目录，默认为 /output/video_rank
     * 你在运行 Job 时使用的输出路径要与这里一致，或者在 application.yml 中配置：
     *
     * hadoop:
     *   video-rank-output-path: /output/video_rank
     */
    @Value("${hadoop.video-rank-output-path:/output/video_rank}")
    private String rankOutputPath;

    @GetMapping("/video/rank")
    public CustomResponse getVideoRank(@RequestParam(value = "limit", required = false) Integer limit) {
        if (limit == null || limit <= 0) {
            limit = 50;
        }
        List<VideoRank> rankList;
        try {
            rankList = readRanksFromHdfs();
        } catch (IOException e) {
            e.printStackTrace();
            return new CustomResponse(500, "从 HDFS 读取排行榜数据失败：" + e.getMessage(), null);
        }

        // 按 score 倒序排序
        rankList.sort(Comparator.comparingDouble(v -> v.getScore() != null ? -v.getScore() : 0.0));

        if (rankList.size() > limit) {
            rankList = new ArrayList<>(rankList.subList(0, limit));
        }

        // 取出 vid 顺序列表
        List<Integer> vidList = new ArrayList<>();
        for (VideoRank vr : rankList) {
            vidList.add(vr.getVid());
        }
        // 查询对应的视频详情（标题、封面、作者等），保持顺序
        List<Map<String, Object>> videoInfoList = videoService.getVideosWithDataByIdList(vidList);

        // 组合排行榜统计 + 视频基础信息，返回给前端
        List<Map<String, Object>> result = new ArrayList<>();
        for (int i = 0; i < rankList.size(); i++) {
            VideoRank vr = rankList.get(i);
            Map<String, Object> info = i < videoInfoList.size() ? videoInfoList.get(i) : Collections.emptyMap();

            Map<String, Object> item = new HashMap<>();
            item.put("rank", i + 1);
            item.put("vid", vr.getVid());
            item.put("play", vr.getPlay());
            item.put("love", vr.getLove());
            item.put("unlove", vr.getUnlove());
            item.put("coin", vr.getCoin());
            item.put("collect", vr.getCollect());
            item.put("score", vr.getScore());
            // video/user/category/stats 都是后端已有结构，前端可按需取字段
            item.putAll(info);

            result.add(item);
        }

        return new CustomResponse(200, "OK", result);
    }

    private List<VideoRank> readRanksFromHdfs() throws IOException {
        List<VideoRank> result = new ArrayList<>();
        Configuration conf = new Configuration();
        conf.set("fs.defaultFS", fsDefaultFS);

        FileSystem fs = null;
        try {
            fs = FileSystem.get(conf);
            Path dirPath = new Path(rankOutputPath);
            if (!fs.exists(dirPath)) {
                throw new IOException("HDFS 目录不存在：" + rankOutputPath);
            }

            RemoteIterator<LocatedFileStatus> files = fs.listFiles(dirPath, false);
            while (files.hasNext()) {
                LocatedFileStatus status = files.next();
                if (!status.isFile() || !status.getPath().getName().startsWith("part-")) {
                    continue;
                }
                readOneFile(fs, status.getPath(), result);
            }
        } finally {
            if (fs != null) {
                try {
                    fs.close();
                } catch (IOException ignore) {
                }
            }
        }
        return result;
    }

    private void readOneFile(FileSystem fs, Path filePath, List<VideoRank> collector) throws IOException {
        try (FSDataInputStream in = fs.open(filePath);
             BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) {
                    continue;
                }
                String[] parts = line.split("\t");
                if (parts.length < 7) {
                    continue;
                }
                try {
                    Integer vid = Integer.parseInt(parts[0]);
                    Integer play = Integer.parseInt(parts[1]);
                    Integer love = Integer.parseInt(parts[2]);
                    Integer unlove = Integer.parseInt(parts[3]);
                    Integer coin = Integer.parseInt(parts[4]);
                    Integer collect = Integer.parseInt(parts[5]);
                    Double score = Double.parseDouble(parts[6]);

                    VideoRank rank = new VideoRank(vid, play, love, unlove, coin, collect, score);
                    collector.add(rank);
                } catch (NumberFormatException ignore) {
                    // 跳过解析失败的行
                }
            }
        }
    }
}


