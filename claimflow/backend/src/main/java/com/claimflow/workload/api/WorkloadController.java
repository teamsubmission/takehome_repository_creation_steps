package com.claimflow.workload.api;

import com.claimflow.contract.api.ExposureApi;
import com.claimflow.contract.api.WorkloadApi;
import com.claimflow.contract.model.Exposure;
import com.claimflow.contract.model.MyWorkload;
import com.claimflow.contract.model.TeamWorkload;
import com.claimflow.shared.security.CurrentActor;
import com.claimflow.workload.application.GetExposureUseCase;
import com.claimflow.workload.application.GetMyWorkloadUseCase;
import com.claimflow.workload.application.GetTeamWorkloadUseCase;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class WorkloadController implements WorkloadApi, ExposureApi {

    private final GetMyWorkloadUseCase myWorkload;
    private final GetTeamWorkloadUseCase teamWorkload;
    private final GetExposureUseCase exposure;
    private final WorkloadApiMapper mapper;
    private final CurrentActor currentActor;

    public WorkloadController(GetMyWorkloadUseCase myWorkload, GetTeamWorkloadUseCase teamWorkload,
                              GetExposureUseCase exposure, WorkloadApiMapper mapper, CurrentActor currentActor) {
        this.myWorkload = myWorkload;
        this.teamWorkload = teamWorkload;
        this.exposure = exposure;
        this.mapper = mapper;
        this.currentActor = currentActor;
    }

    @Override
    public ResponseEntity<MyWorkload> getMyWorkload() {
        return ResponseEntity.ok(mapper.toDto(myWorkload.handle(currentActor.get())));
    }

    @Override
    public ResponseEntity<TeamWorkload> getTeamWorkload() {
        return ResponseEntity.ok(mapper.toDto(teamWorkload.handle(currentActor.get())));
    }

    @Override
    public ResponseEntity<Exposure> getExposure() {
        return ResponseEntity.ok(mapper.toDto(exposure.handle(currentActor.get())));
    }
}
