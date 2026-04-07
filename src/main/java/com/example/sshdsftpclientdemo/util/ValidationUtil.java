package com.example.sshdsftpclientdemo.util;


import org.hibernate.validator.HibernateValidator;
import org.springframework.util.CollectionUtils;

import javax.validation.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class ValidationUtil {
    private ValidationUtil() {
    }

    private enum Validate {
        /**
         * Validator INSTANCE
         */
        INSTANCE;
        final Validator validator = Validation.byProvider(HibernateValidator.class)
                .configure()
                .failFast(true)
                .buildValidatorFactory()
                .getValidator();
    }

    private static Validator validator = Validation
            .byProvider(HibernateValidator.class)
            .configure()
            .failFast(false)
            .buildValidatorFactory()
            .getValidator();

    public static void valid(@Valid Object obj) {
        Set<ConstraintViolation<@Valid Object>> validateSet = Validate.INSTANCE.validator.validate(obj);
        if (!CollectionUtils.isEmpty(validateSet)) {
            String messages = validateSet.stream()
                    .map(ConstraintViolation::getMessage)
                    .reduce((m1, m2) -> m1 + "；" + m2)
                    .orElse("参数输入有误！");
            throw new ValidationException(messages);
        }
    }

    public static <T> List<String> validate(T obj) {
        List<String> list = new ArrayList<>();
        Set<ConstraintViolation<T>> violations = validator.validate(obj);
        for (ConstraintViolation<T> violation : violations) {
            list.add(violation.getMessage());
        }
        return list;
    }
}