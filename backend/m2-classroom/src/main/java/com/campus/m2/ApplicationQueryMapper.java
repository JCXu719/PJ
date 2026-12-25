package com.campus.m2;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
interface ApplicationQueryMapper {
    long count(@Param("q") ApplicationQuery query);
    List<Map<String, Object>> find(@Param("q") ApplicationQuery query, @Param("id") Long id);
    List<Map<String, Object>> tasks(@Param("id") long id);
}
