package com.claimflow.policy.api;

import com.claimflow.contract.model.Money;
import com.claimflow.contract.model.Policy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.Currency;

@Mapper
public interface PolicyApiMapper {

    @Mapping(target = "currency", expression = "java(policy.sumInsured().currency().getCurrencyCode())")
    Policy toDto(com.claimflow.policy.domain.Policy policy);

    Money toDto(com.claimflow.shared.domain.Money money);

    default String map(Currency currency) {
        return currency.getCurrencyCode();
    }
}
