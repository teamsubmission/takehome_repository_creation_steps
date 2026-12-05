package com.claimflow.workload.api;

import com.claimflow.contract.model.AgeingBuckets;
import com.claimflow.contract.model.CurrencyExposure;
import com.claimflow.contract.model.Exposure;
import com.claimflow.contract.model.ExposureLine;
import com.claimflow.contract.model.HandlerWorkload;
import com.claimflow.contract.model.MyWorkload;
import com.claimflow.contract.model.TeamWorkload;
import com.claimflow.workload.application.ExposureView;
import com.claimflow.workload.application.MyWorkloadView;
import com.claimflow.workload.application.TeamWorkloadView;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Mapper
public interface WorkloadApiMapper {

    @Mapping(target = "ageing", expression = "java(ageing(view))")
    MyWorkload toDto(MyWorkloadView view);

    TeamWorkload toDto(TeamWorkloadView view);

    HandlerWorkload toDto(TeamWorkloadView.HandlerWorkload view);

    Exposure toDto(ExposureView view);

    CurrencyExposure toDto(ExposureView.CurrencyExposure view);

    ExposureLine toDto(ExposureView.Line view);

    default AgeingBuckets ageing(MyWorkloadView view) {
        return new AgeingBuckets(view.days0To7(), view.days8To14(), view.over14Days());
    }

    default OffsetDateTime map(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
