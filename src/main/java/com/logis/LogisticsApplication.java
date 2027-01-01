package com.logis;

import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class LogisticsApplication {
    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC")); // 저장은 UTC, 화면 표시는 한국 시간 (dw 배치도 UTC 기준)
        SpringApplication.run(LogisticsApplication.class, args);
    }
}
