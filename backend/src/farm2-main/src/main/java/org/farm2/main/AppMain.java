package org.farm2.main;

import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.annotations.Mapper;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
// 只注册带 @Mapper 的接口，避免把 org.farm2.search.api 等纯 SPI 接口误当 Mapper 扫描
@MapperScan(basePackages = "org.farm2", annotationClass = Mapper.class)
@ComponentScan(basePackages = {"org.farm2","com.farm2"})
@Slf4j
@EnableAsync
@EnableScheduling
public class AppMain {

    public static void main(String[] args) {
        SpringApplication.run(AppMain.class, args);
    }

}
