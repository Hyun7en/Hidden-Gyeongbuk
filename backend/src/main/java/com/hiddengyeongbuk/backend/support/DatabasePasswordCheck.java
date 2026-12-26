package com.hiddengyeongbuk.backend.support;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 로컬이 아닌데 DB 비밀번호가 비어 있으면 기동을 멈춘다.
 *
 * <p>빈을 만들기 전에 도는 {@link BeanFactoryPostProcessor}로 둔다 — 일반 빈으로 두면 DB 연결이
 * 먼저 실패해, 설정이 빠진 것인지 DB가 문제인지 로그로 구분할 수 없다.
 */
@Component
@Profile("!local")
class DatabasePasswordCheck implements BeanFactoryPostProcessor {

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
        Environment environment = beanFactory.getBean(Environment.class);
        if (!StringUtils.hasText(environment.getProperty("spring.datasource.password"))) {
            throw new IllegalStateException(
                    "DB 비밀번호가 비어 있다. DB_PASSWORD를 지정하거나, 로컬이면 SPRING_PROFILES_ACTIVE=local로 띄운다");
        }
    }
}
