package com.claimflow.policy.api;

import com.claimflow.contract.api.PoliciesApi;
import com.claimflow.contract.model.Policy;
import com.claimflow.policy.application.PolicyDirectory;
import com.claimflow.shared.security.CurrentActor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class PolicyController implements PoliciesApi {

    private final PolicyDirectory policies;
    private final PolicyApiMapper mapper;
    private final CurrentActor currentActor;

    public PolicyController(PolicyDirectory policies, PolicyApiMapper mapper, CurrentActor currentActor) {
        this.policies = policies;
        this.mapper = mapper;
        this.currentActor = currentActor;
    }

    @Override
    public ResponseEntity<List<Policy>> listMyPolicies() {
        return ResponseEntity.ok(policies.policiesHeldBy(currentActor.get().id()).stream().map(mapper::toDto).toList());
    }
}
