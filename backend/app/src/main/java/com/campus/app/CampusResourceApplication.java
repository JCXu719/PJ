package com.campus.app;

import org.apache.ibatis.annotations.Mapper;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@org.springframework.scheduling.annotation.EnableScheduling
@MapperScan(basePackages = {"com.campus.d.space", "com.campus.m1", "com.campus.m2"}, annotationClass = Mapper.class)
@SpringBootApplication(scanBasePackages = "com.campus")
public class CampusResourceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CampusResourceApplication.class, args);
    }
}
