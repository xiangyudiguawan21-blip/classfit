package com.classfit.utils;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.classfit.result.PageResult;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

public class PageUtil {
    public static <T> PageResult<T> toPageResult(IPage<T> page) {
        return new PageResult<>((int) page.getTotal(), (int) page.getPages(), page.getRecords());
    }

    public static <T, R> PageResult<R> toPageResult(IPage<T> page, Function<T, R> converter) {
        List<R> records = page.getRecords().stream().map(converter).collect(Collectors.toList());
        return new PageResult<>((int) page.getTotal(), (int) page.getPages(), records);
    }
}