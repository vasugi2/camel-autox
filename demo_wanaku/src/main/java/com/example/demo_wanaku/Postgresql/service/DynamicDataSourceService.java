package com.example.demo_wanaku.Postgresql.service;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.apache.camel.CamelContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class DynamicDataSourceService {

    private static final Logger LOG = LoggerFactory.getLogger(DynamicDataSourceService.class);

    private final Map<String, DataSource> dataSourceCache = new ConcurrentHashMap<>();
    private final CamelContext camelContext;

    @Autowired
    public DynamicDataSourceService(CamelContext camelContext) {
        this.camelContext = camelContext;
    }

    public synchronized String getOrCreateAndRegister(String url, String username, String password) {
        String beanName = "ds_" + Math.abs((url + username).hashCode());

        if (dataSourceCache.containsKey(beanName)) {
            LOG.info("Reusing existing datasource: {}", beanName);
            return beanName;
        }

        LOG.info("Creating new datasource: {} for URL: {}", beanName, url);

        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(url);
        config.setUsername(username);
        config.setPassword(password);
        config.setMaximumPoolSize(5);
        config.setMinimumIdle(1);
        config.setConnectionTimeout(30000);
        config.setIdleTimeout(600000);
        config.setMaxLifetime(1800000);

        HikariDataSource dataSource = new HikariDataSource(config);
        dataSourceCache.put(beanName, dataSource);

        // Register with Camel context
        camelContext.getRegistry().bind(beanName, dataSource);

        return beanName;
    }
}