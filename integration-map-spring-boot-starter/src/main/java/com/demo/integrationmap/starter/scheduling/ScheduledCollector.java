package com.demo.integrationmap.starter.scheduling;

import com.demo.integrationmap.bytecode.MethodRef;
import com.demo.integrationmap.model.OperationKind;
import com.demo.integrationmap.model.ScheduleInfo;
import com.demo.integrationmap.starter.OperationCollector;
import com.demo.integrationmap.starter.OperationDraft;
import com.demo.integrationmap.starter.ScanContext;
import com.demo.integrationmap.starter.support.Descriptions;
import com.demo.integrationmap.starter.support.Types;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.annotation.Schedules;
import org.springframework.util.ReflectionUtils;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * SCHEDULED: {@code @Scheduled} methods of app beans, with cron, fixedDelay or fixedRate resolved.
 * They are entry points, like endpoints and listeners.
 */
public class ScheduledCollector implements OperationCollector, Ordered {

    @Override
    public String name() {
        return "@Scheduled";
    }

    @Override
    public int getOrder() {
        return 50;
    }

    @Override
    public void collect(ScanContext context) {
        context.forEachAppBean((beanName, type) -> {
            List<Method> methods = new ArrayList<>(Arrays.asList(
                    ReflectionUtils.getUniqueDeclaredMethods(type, ReflectionUtils.USER_DECLARED_METHODS)));
            methods.sort(Comparator.comparing(Method::getName));
            for (Method method : methods) {
                for (Scheduled scheduled : AnnotatedElementUtils.getMergedRepeatableAnnotations(method, Scheduled.class, Schedules.class)) {
                    context.add(draft(context, type, method, scheduled));
                }
            }
        });
    }

    private OperationDraft draft(ScanContext context, Class<?> type, Method method, Scheduled scheduled) {
        OperationDraft draft = new OperationDraft(OperationKind.SCHEDULED);
        draft.ownerClass = type;
        draft.methodName = method.getName();
        draft.parameterTypeNames = Types.simpleNames(method.getParameterTypes());
        draft.method = method;
        draft.entryMethod = MethodRef.of(method);
        draft.op.handler = type.getName() + "#" + method.getName();
        draft.op.description = Descriptions.describe(method, type);
        draft.op.technical = Descriptions.technical(method, type) ? Boolean.TRUE : null;

        TimeUnit unit = scheduled.timeUnit();
        String cron = null;
        String fixedDelay = null;
        String fixedRate = null;
        String source = null;
        if (StringUtils.hasText(scheduled.cron())) {
            cron = resolve(context, scheduled.cron());
            source = scheduled.cron().equals(cron) ? null : scheduled.cron();
        } else if (StringUtils.hasText(scheduled.fixedDelayString())) {
            fixedDelay = resolve(context, scheduled.fixedDelayString());
            source = scheduled.fixedDelayString().equals(fixedDelay) ? null : scheduled.fixedDelayString();
        } else if (scheduled.fixedDelay() >= 0) {
            fixedDelay = duration(scheduled.fixedDelay(), unit);
        } else if (StringUtils.hasText(scheduled.fixedRateString())) {
            fixedRate = resolve(context, scheduled.fixedRateString());
            source = scheduled.fixedRateString().equals(fixedRate) ? null : scheduled.fixedRateString();
        } else if (scheduled.fixedRate() >= 0) {
            fixedRate = duration(scheduled.fixedRate(), unit);
        }
        String initialDelay = StringUtils.hasText(scheduled.initialDelayString())
                ? resolve(context, scheduled.initialDelayString())
                : scheduled.initialDelay() >= 0 ? duration(scheduled.initialDelay(), unit) : null;
        String zone = StringUtils.hasText(scheduled.zone()) ? resolve(context, scheduled.zone()) : null;
        draft.op.schedule = new ScheduleInfo(cron, fixedDelay, fixedRate, initialDelay, zone, source);
        return draft;
    }

    private static String resolve(ScanContext context, String value) {
        try {
            String resolved = context.beanFactory().resolveEmbeddedValue(value);
            return resolved == null ? value : resolved;
        } catch (IllegalArgumentException e) {
            return context.resolvePlaceholders(value);
        }
    }

    private static String duration(long amount, TimeUnit unit) {
        return Duration.of(amount, unit.toChronoUnit()).toString();
    }
}
