package com.eitc.apiserver.core.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.filter.Filter;
import ch.qos.logback.core.spi.FilterReply;

/**
 * Passes only events logged while a route is being handled (route log files).
 */
public final class RoutedEventFilter extends Filter<ILoggingEvent> {

    @Override
    public FilterReply decide(ILoggingEvent event) {
        return event.getMDCPropertyMap().containsKey(LogKeys.ROUTE)
                ? FilterReply.NEUTRAL
                : FilterReply.DENY;
    }
}
