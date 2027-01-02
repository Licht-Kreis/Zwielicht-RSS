/*
 * Copyright 2026 Sasikanth Miriyampalli
 *
 * Licensed under the GPL, Version 3.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.gnu.org/licenses/gpl-3.0.en.html
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package dev.sasikanth.rss.reader.utils

import androidx.compose.ui.unit.dp
import dev.sasikanth.rss.reader.data.utils.Constants

object Constants {
  const val EPSILON = 1e-6f

  // Keeps forms and lists readable on wide windows; full-window screens center
  // their content within this width.
  val MAX_CONTENT_WIDTH = 640.dp
  const val REPORT_ISSUE_LINK = "https://github.com/Licht-Kreis/Zwielicht-RSS/issues"

  const val ABOUT_REISBYFE_NAME = "Reisbyfe"
  const val ABOUT_REISBYFE_PIC = "https://github.com/Reisbyfe.png?size=250"
  const val ABOUT_REISBYFE_GITHUB = "https://github.com/Reisbyfe"
  const val ABOUT_REISBYFE_WEBSITE = "https://licht-kreis.github.io/"
  const val ABOUT_REISBYFE_BLUESKY = "https://bsky.app/profile/licht-kreis.github.io"

  const val ABOUT_ORG_NAME = "Licht-Kreis"
  const val ABOUT_ORG_PIC = "https://github.com/Licht-Kreis.png?size=250"
  const val ABOUT_ORG_REPO = "https://github.com/Licht-Kreis/Zwielicht-RSS"
  const val ABOUT_ORG_ARCHIVE = "https://licht-kreis.github.io/archive/"

  const val UPSTREAM_REPO_LINK = "https://github.com/msasikanth/twine"
  const val OPEN_SOURCE_LINK = "https://github.com/Licht-Kreis/Zwielicht-RSS"

  const val DONT_KILL_MY_APP_LINK = "https://dontkillmyapp.com/"

  const val MINIMUM_REQUIRED_SEARCH_CHARACTERS = 3

  const val BADGE_COUNT_TRIM_LIMIT = 99

  const val ITEM_READ_ALPHA = 0.65f
  const val ITEM_UNREAD_ALPHA = 1f

  const val IOS_APP_GROUP = Constants.APP_GROUP

  const val BULLET_POINT = "\u2022"
}
