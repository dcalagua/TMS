package com.ebim.tms.performance;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * Counts every SQL statement the application sends, whichever API sent it (Hibernate, JdbcClient,
 * NamedParameterJdbcTemplate) - Hibernate statistics alone miss the native read paths, which are
 * most of the hot ones.
 *
 * <p>The tenant binding of ADR-005 ({@code set_config}, {@code SET ROLE}, {@code RESET ROLE}) is
 * counted apart, as {@link #binding()}: it is a fixed cost per connection checkout, not a property
 * of the endpoint, and mixing it in would hide an N+1 behind a constant.
 *
 * <p>Process-wide counters: the harness reads them around one request at a time (single-user phase
 * only). Under concurrency they are not attributed.
 */
public final class StatementCountingDataSource extends DelegatingDataSource {

    private static final AtomicLong APPLICATION = new AtomicLong();
    private static final AtomicLong BINDING = new AtomicLong();
    private static final AtomicLong CONNECTIONS = new AtomicLong();

    StatementCountingDataSource(DataSource delegate) {
        super(delegate);
    }

    public static long application() {
        return APPLICATION.get();
    }

    public static long binding() {
        return BINDING.get();
    }

    public static long connections() {
        return CONNECTIONS.get();
    }

    @Override
    public Connection getConnection() throws SQLException {
        return counting(super.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return counting(super.getConnection(username, password));
    }

    private static Connection counting(Connection connection) {
        CONNECTIONS.incrementAndGet();
        return (Connection) Proxy.newProxyInstance(StatementCountingDataSource.class.getClassLoader(),
                new Class<?>[] {Connection.class}, new CountingConnection(connection));
    }

    static void count(String sql) {
        String head = sql == null ? "" : sql.stripLeading().toLowerCase(Locale.ROOT);
        if (head.startsWith("select set_config") || head.startsWith("set role") || head.startsWith("reset role")) {
            BINDING.incrementAndGet();
        } else {
            APPLICATION.incrementAndGet();
        }
    }

    private record CountingConnection(Connection delegate) implements InvocationHandler {
        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            if (("prepareStatement".equals(name) || "prepareCall".equals(name)) && args != null
                    && args[0] instanceof String sql) {
                count(sql);
            }
            Object result;
            try {
                result = method.invoke(delegate, args);
            } catch (InvocationTargetException failed) {
                throw failed.getCause();
            }
            if ("createStatement".equals(name) && result instanceof java.sql.Statement statement) {
                return Proxy.newProxyInstance(StatementCountingDataSource.class.getClassLoader(),
                        new Class<?>[] {java.sql.Statement.class}, new CountingStatement(statement));
            }
            if ("unwrap".equals(name) && args != null && args[0] instanceof Class<?> type && type.isInstance(delegate)) {
                return delegate;
            }
            return result;
        }
    }

    private record CountingStatement(java.sql.Statement delegate) implements InvocationHandler {
        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if (method.getName().startsWith("execute") && args != null && args.length > 0
                    && args[0] instanceof String sql) {
                count(sql);
            }
            try {
                return method.invoke(delegate, args);
            } catch (InvocationTargetException failed) {
                throw failed.getCause();
            }
        }
    }

    /** Wraps the application's DataSource. Registered by the perf test's configuration only. */
    public static final class Installer implements BeanPostProcessor {
        @Override
        public Object postProcessAfterInitialization(Object bean, String beanName) {
            if (bean instanceof DataSource dataSource && "dataSource".equals(beanName)
                    && !(bean instanceof StatementCountingDataSource)) {
                return new StatementCountingDataSource(dataSource);
            }
            return bean;
        }
    }
}
