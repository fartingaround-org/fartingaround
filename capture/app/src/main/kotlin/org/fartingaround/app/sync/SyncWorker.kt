package org.fartingaround.app.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import org.fartingaround.app.model.LocalStory
import org.fartingaround.app.model.Stamp
import org.fartingaround.app.model.SyncState
import org.fartingaround.app.model.label
import org.fartingaround.app.CaptureApp
import org.fartingaround.app.MainActivity
import org.fartingaround.app.R
import java.util.concurrent.TimeUnit

/**
 * Runs SyncEngine.syncStory for one story as a WorkManager job, so uploads
 * keep going after the app is backgrounded or swiped away. It's expedited and
 * promoted to a foreground service (with a progress notification) because a
 * multi-hundred-MB video PUT can take minutes — longer than Android lets plain
 * background work run.
 *
 * There are two kinds of job. A *post* ([post]) is someone pressing Post: it
 * goes on any connection, and waits for one when there is none. A *save*
 * ([save]) is a story looking after itself, so it can be picked up on the
 * laptop: a draft, or changes to a posted one that wait for Update. One with film in it waits for Wi-Fi.
 *
 * Not reaching the site is tried again by itself, further and further apart.
 * Anything else stops: the error is on the story (and the pending media item)
 * for the UI to show. A 409 conflict is likewise stored on the story; the
 * editor offers keep-mine / take-theirs.
 */
class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

	override suspend fun doWork(): Result {
		val localId = inputData.getString(KEY_STORY_ID) ?: return Result.failure()
		val app = applicationContext as CaptureApp
		val quiet = inputData.getBoolean(KEY_QUIET, false)
		val before = app.storyStore.get(localId) ?: return Result.success() // removed from the phone while it waited
		val title = before.doc.label

		val site = app.settings.load().siteHost
		if (before.isDirty) runCatching { setForeground(foregroundInfo(title, site, before.postTo != null)) } // may be refused when the app is in the background on 12+; the work still runs
		return try {
			val after = app.syncEngine.syncStory(localId, quiet)
			// It went out by itself, some time after Post was pressed: say so.
			val waited = System.currentTimeMillis() - inputData.getLong(KEY_ASKED_AT, 0)
			if (before.postTo in setOf(Stamp.EVERYONE, Stamp.MEMBERS) && after.postTo == null && waited > WORTH_SAYING_MS) {
				notify(if (before.stampOnly) "New stamp: $title" else "It’s out: $title", if (after.isPrivate) "Your members have it." else "Everyone can see it.", android.R.drawable.stat_sys_upload_done)
			}
			Result.success()
		} catch (e: CancellationException) {
			throw e
		} catch (e: SyncEngine.ConflictException) {
			if (!quiet) notify("It didn’t go out: $title", e.message ?: "Changed on the site", android.R.drawable.stat_notify_error)
			Result.failure(workDataOf(KEY_ERROR to (e.message ?: "conflict")))
		} catch (e: Exception) {
			if (e is SyncEngine.SyncException && e.offline && runAttemptCount < MAX_TRIES) return Result.retry()
			// State is already persisted on the story; surface the error in the notification briefly.
			if (!quiet) notify("It didn’t go out: $title", e.message ?: "Sync failed", android.R.drawable.stat_notify_error)
			Result.failure(workDataOf(KEY_ERROR to (e.message ?: "Sync failed")))
		}
	}

	override suspend fun getForegroundInfo(): ForegroundInfo =
		foregroundInfo("Your story", (applicationContext as CaptureApp).settings.load().siteHost, inputData.getBoolean(KEY_QUIET, false).not())

	private fun foregroundInfo(title: String, site: String, posting: Boolean): ForegroundInfo {
		ensureChannel(applicationContext)
		val open = PendingIntent.getActivity(
			applicationContext, 0, Intent(applicationContext, MainActivity::class.java),
			PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
		)
		val n = NotificationCompat.Builder(applicationContext, CHANNEL)
			.setSmallIcon(android.R.drawable.stat_sys_upload)
			.setContentTitle((if (posting) "Posting" else "Saving") + if (site.isBlank()) "" else " to $site")
			.setContentText(title)
			.setOngoing(true)
			.setProgress(0, 0, true)
			.setContentIntent(open)
			.build()
		return ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
	}

	private fun notify(title: String, message: String, icon: Int) {
		val nm = applicationContext.getSystemService(NotificationManager::class.java)
		val n = NotificationCompat.Builder(applicationContext, CHANNEL)
			.setSmallIcon(icon)
			.setContentTitle(title)
			.setContentText(message)
			.setStyle(NotificationCompat.BigTextStyle().bigText(message))
			.setAutoCancel(true)
			.build()
		runCatching { nm.notify(NOTIFICATION_ID + 1, n) } // POST_NOTIFICATIONS may be denied; that's fine
	}

	companion object {
		const val KEY_STORY_ID = "storyId"
		const val KEY_ERROR = "error"
		private const val KEY_QUIET = "quiet"
		private const val KEY_ASKED_AT = "askedAt"
		/** Sooner than this and the person is most likely still looking at the app. */
		private const val WORTH_SAYING_MS = 20_000L
		/** Ten seconds, then twenty, doubling up to five hours: days of trying. */
		private const val MAX_TRIES = 30
		const val CHANNEL = "sync"
		private const val NOTIFICATION_ID = 41

		fun ensureChannel(context: Context) {
			val nm = context.getSystemService(NotificationManager::class.java)
			if (nm.getNotificationChannel(CHANNEL) == null) {
				nm.createNotificationChannel(
					NotificationChannel(CHANNEL, context.getString(R.string.sync_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
						description = context.getString(R.string.sync_channel_desc)
					}
				)
			}
		}

		/**
		 * Someone pressed Post, Update, Take it back or Try now: send it on any
		 * connection, starting over if an earlier one is waiting its turn to retry.
		 */
		fun post(context: Context, localId: String) =
			enqueue(context, "sync-$localId", localId, quiet = false, NetworkType.CONNECTED, ExistingWorkPolicy.REPLACE)

		/** Thought better of it: stop waiting. */
		fun unpost(context: Context, localId: String) { WorkManager.getInstance(context).cancelUniqueWork("sync-$localId") }

		/** Put down for now: let the site have it too. Readers of a posted story see nothing new. */
		fun save(context: Context, story: LocalStory) {
			if (!story.isDirty || story.postTo != null || story.conflict != null) return
			val film = story.pending.any { it.kind == "video" }
			enqueue(
				context, "save-${story.localId}", story.localId, quiet = true,
				if (film) NetworkType.UNMETERED else NetworkType.CONNECTED,
				if (story.docSync == SyncState.SYNCING) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE
			)
		}

		private fun enqueue(context: Context, name: String, localId: String, quiet: Boolean, network: NetworkType, policy: ExistingWorkPolicy) {
			val req = OneTimeWorkRequestBuilder<SyncWorker>()
				.setInputData(workDataOf(KEY_STORY_ID to localId, KEY_QUIET to quiet, KEY_ASKED_AT to System.currentTimeMillis()))
				.setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
				.setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
				.apply { if (!quiet) setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST) }
				.addTag(TAG)
				.build()
			WorkManager.getInstance(context).enqueueUniqueWork(name, policy, req)
		}

		const val TAG = "sync"
	}
}
