package com.smarthis;

import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.SpringBootContextLoader;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestContextManager;
import org.springframework.test.context.web.WebAppConfiguration;

// Spring 7 的 SpringExtension 调用了 JUnit 6 的 Store API。
// 通过 TestContextManager 把 Boot Test 的上下文与注入接到 Jupiter 5 生命周期。
@org.springframework.test.context.TestPropertySource(properties = "smarthis.booking-clock=08:30")
@WebAppConfiguration
@ContextConfiguration(classes = SmartHisApplication.class, loader = SpringBootContextLoader.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public abstract class IntegrationTest {
    private final TestContextManager manager = new TestContextManager(getClass());

    @BeforeAll
    void loadContext() throws Exception {
        manager.beforeTestClass();
        manager.prepareTestInstance(this);
    }

    @AfterAll
    void closeContext() throws Exception {
        manager.afterTestClass();
    }
}
