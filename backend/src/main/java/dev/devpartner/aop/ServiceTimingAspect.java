package dev.devpartner.aop;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * AOP stands for Aspect-Oriented Programming. It lets us run shared code around a method.
 * <p>Responsibility — When debug logging is on, time each service call and log how long it took.
 */
@Aspect
@Component
public class ServiceTimingAspect {
    private static final Logger log = LoggerFactory.getLogger(ServiceTimingAspect.class);

    @Around("execution(public * dev.devpartner.service..*Service.*(..))")
    public Object measure(ProceedingJoinPoint call) throws Throwable {
        if (!log.isDebugEnabled()) {
            return call.proceed();
        }
        long start = System.nanoTime();
        try {
            return call.proceed();
        } finally {
            long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            log.debug("{} completed in {} ms", call.getSignature().toShortString(), elapsed);
        }
    }
}
