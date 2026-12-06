package com.insure.platform.config.persistence;

import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.insure.platform.config.api.VersionInfo;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** 读写产品版本及其状态，历史查询仅返回元数据以减少长文本传输。 */
@Mapper
public interface ProductConfigMapper extends BaseMapper<ProductConfigRow> {
    // 首次发布也能插入或更新一行，利用 InnoDB 排他锁让同一产品的写事务依次执行。
    @Insert("""
            INSERT INTO t_product_config_lock(product_code) VALUES(#{code})
            ON DUPLICATE KEY UPDATE product_code = #{code}
            """)
    int lockProduct(@Param("code") String code);

    @Select("SELECT COALESCE(MAX(version), 0) FROM t_product_config WHERE product_code = #{code}")
    int maxVersion(@Param("code") String code);

    @Select("SELECT * FROM t_product_config WHERE product_code = #{code} AND status = 'PUBLISHED'")
    ProductConfigRow findActive(@Param("code") String code);

    @Select("SELECT * FROM t_product_config WHERE product_code = #{code} AND version = #{version}")
    ProductConfigRow findVersion(@Param("code") String code, @Param("version") int version);

    @Update("UPDATE t_product_config SET status = 'ARCHIVED' WHERE product_code = #{code} AND status = 'PUBLISHED'")
    int archiveActive(@Param("code") String code);

    @Update("UPDATE t_product_config SET status = 'PUBLISHED' WHERE product_code = #{code} AND version = #{version}")
    int activate(@Param("code") String code, @Param("version") int version);

    @Select("""
            SELECT product_code, product_name, version, status, remark, created_at, updated_at
            FROM t_product_config WHERE product_code = #{code} ORDER BY version DESC
            """)
    List<VersionInfo> listVersions(@Param("code") String code);
}
