package com.eitc.apiserver.core.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.filter.Filter;
import ch.qos.logback.core.spi.FilterReply;

/**
 * Passes events outside any route, plus every ERROR (server.log).
 */
public final class ServerEventFilter extends Filter<ILoggingEvent> {

    @Override
    public FilterReply decide(ILoggingEvent event) {
        boolean routed = event.getMDCPropertyMap().containsKey(LogKeys.ROUTE);
        return !routed || event.getLevel().isGreaterOrEqual(Level.ERROR)
                ? FilterReply.NEUTRAL
                : FilterReply.DENY;
    }
}
