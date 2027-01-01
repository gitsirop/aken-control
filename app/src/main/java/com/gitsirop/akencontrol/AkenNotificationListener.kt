package com.gitsirop.akencontrol

import android.service.notification.NotificationListenerService

/**
 * System-bound notification listener component used only as the authorization
 * token for MediaSessionManager.getActiveSessions(). MainActivity reads active
 * media sessions through MediaController; it does not store notification text.
 */
class AkenNotificationListener : NotificationListenerService()
