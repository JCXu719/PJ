package com.campus.d.space.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

@Configuration
@MapperScan("com.campus.d.space.mapper")
public class SpaceConfig {
}
