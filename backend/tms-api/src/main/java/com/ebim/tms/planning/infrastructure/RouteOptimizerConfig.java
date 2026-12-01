package com.ebim.tms.planning.infrastructure;

import com.ebim.tms.planning.application.optimization.PartitionedRouteSequenceOptimizer;
import com.ebim.tms.planning.application.optimization.RouteOptimizationProperties;
import com.ebim.tms.planning.application.optimization.RouteSequenceOptimizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * The {@link RouteSequenceOptimizer} the product injects: jsprit, behind the zone split that makes a
 * large day tractable (ADR-034 scale addendum). Below the split threshold the decorator hands the
 * problem straight to jsprit, so single-trip resequencing and en-route insertion are unchanged.
 */
@Configuration
public class RouteOptimizerConfig {

    @Bean(destroyMethod = "close")
    @Primary
    public PartitionedRouteSequenceOptimizer routeSequenceOptimizer(JspritRouteSequenceOptimizer jsprit,
            RouteOptimizationProperties properties) {
        return new PartitionedRouteSequenceOptimizer(jsprit, properties.partitionFromJobs(),
                properties.jobsPerPartition(), properties.parallelism());
    }
}
