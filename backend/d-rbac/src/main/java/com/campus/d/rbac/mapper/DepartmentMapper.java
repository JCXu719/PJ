package com.campus.d.rbac.mapper;

import com.campus.d.rbac.domain.Department;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface DepartmentMapper {

    List<Department> findAll();

    Department findById(@Param("id") Long id);
}
