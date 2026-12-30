package com.ayman.inventorymanagementsystem;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;

public final class CapturedLogs implements AutoCloseable {

    private final Logger logger;
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    public CapturedLogs() {
        logger = (Logger) LoggerFactory.getLogger(
                org.slf4j.Logger.ROOT_LOGGER_NAME
        );
        appender.start();
        logger.addAppender(appender);
    }

    public String messages() {
        StringBuilder messages = new StringBuilder();
        for (ILoggingEvent event : appender.list) {
            messages.append(event.getFormattedMessage()).append('\n');
            if (event.getThrowableProxy() != null
                    && event.getThrowableProxy().getMessage() != null) {
                messages.append(event.getThrowableProxy().getMessage())
                        .append('\n');
            }
        }
        return messages.toString();
    }

    @Override
    public void close() {
        logger.detachAppender(appender);
        appender.stop();
    }
}
