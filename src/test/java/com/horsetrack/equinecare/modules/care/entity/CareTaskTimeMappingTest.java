package com.horsetrack.equinecare.modules.care.entity;

import jakarta.persistence.Entity;
import org.hibernate.cfg.Configuration;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.metamodel.mapping.BasicValuedModelPart;
import org.hibernate.type.descriptor.WrapperOptions;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;

import java.sql.ResultSet;
import java.sql.PreparedStatement;
import java.sql.Time;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class CareTaskTimeMappingTest {
    @Test
    void readsSqlServerFractionalTimeWithoutNegativeEpochConversion() throws Exception {
        Configuration cfg = new Configuration();
        cfg.setProperty("hibernate.dialect", "org.hibernate.dialect.SQLServerDialect");
        cfg.setProperty("hibernate.boot.allow_jdbc_metadata_access", "false");
        cfg.setProperty("hibernate.hbm2ddl.auto", "none");
        var scan = new ClassPathScanningCandidateComponentProvider(false);
        scan.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
        for (var bean : scan.findCandidateComponents("com.horsetrack.equinecare")) {
            cfg.addAnnotatedClass(Class.forName(bean.getBeanClassName(), false, getClass().getClassLoader()));
        }
        try (var factory = cfg.buildSessionFactory()) {
            var model = factory.unwrap(SessionFactoryImplementor.class).getRuntimeMetamodels()
                    .getMappingMetamodel().getEntityDescriptor(CareTask.class);
            var mapping = ((BasicValuedModelPart) model.findAttributeMapping("scheduledTime")).getJdbcMapping();
            var row = mock(ResultSet.class);
            var time = LocalTime.parse("06:29:30.7549895");
            // SQL Server TIME can be returned with a pre-1970 date in java.sql.Time.
            when(row.getTime(1)).thenReturn(new Time(-245L));
            when(row.getObject(1, LocalTime.class)).thenReturn(time);
            var actual = mapping.getJdbcValueExtractor().extract(row, 1, mock(WrapperOptions.class));
            assertThat(actual).isEqualTo(time);
            verify(row, never()).getTime(anyInt());
            var insert = mock(PreparedStatement.class);
            mapping.getJdbcValueBinder().bind(insert, time, 2, mock(WrapperOptions.class));
            verify(insert).setObject(2, time, java.sql.Types.TIME);
        }
    }
}
