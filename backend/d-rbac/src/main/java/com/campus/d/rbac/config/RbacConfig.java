package com.campus.d.rbac.config;

import com.campus.d.rbac.security.JwtProperties;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@MapperScan("com.campus.d.rbac.mapper")
@EnableConfigurationProperties(JwtProperties.class)
public class RbacConfig {
}
