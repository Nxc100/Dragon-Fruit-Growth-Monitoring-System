package cn.dragonfruit.growth.db;

import org.apache.ibatis.annotations.InsertProvider;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.SelectProvider;
import org.apache.ibatis.annotations.UpdateProvider;

import java.util.List;
import java.util.Map;

@Mapper
public interface DataMapper {
    @SelectProvider(type = Statement.class, method = "bind")
    List<Map<String, Object>> query(Statement query);

    @InsertProvider(type = Statement.class, method = "bind")
    @Options(useGeneratedKeys = true, keyProperty = "generatedId")
    int insert(Statement query);

    @UpdateProvider(type = Statement.class, method = "bind")
    int update(Statement query);
}
