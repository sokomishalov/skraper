/*
 * Copyright (c) 2019-present Mikhael Sokolov
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package ru.sokomishalov.skraper.bot.telegram.web

import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.withContext
import org.springframework.http.MediaType.APPLICATION_JSON_VALUE
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import org.telegram.telegrambots.meta.api.methods.botapimethods.BotApiMethod
import org.telegram.telegrambots.meta.api.methods.botapimethods.PartialBotApiMethod
import org.telegram.telegrambots.meta.api.objects.Update
import org.telegram.telegrambots.meta.generics.TelegramClient
import ru.sokomishalov.skraper.bot.telegram.service.SkraperBot
import ru.sokomishalov.skraper.bot.telegram.service.send
import tools.jackson.databind.json.JsonMapper

/**
 * Telegram objects carry Jackson 3 annotations, so they are (de)serialized with telegrambots' own Jackson 3
 * rather than with the Jackson 2 codecs of Spring WebFlux.
 *
 * @author sokomishalov
 */
@RestController
class WebhookController(
    private val bot: SkraperBot,
    private val telegramClient: TelegramClient
) {

    @PostMapping("/webhook", produces = [APPLICATION_JSON_VALUE])
    suspend fun webhook(@RequestBody body: String): String? {
        val update = JSON.readValue(body, Update::class.java)
        return when (val method = bot.receive(update)) {
            is BotApiMethod<*> -> JSON.writeValueAsString(method)
            is PartialBotApiMethod<*> -> withContext(IO) { telegramClient.send(method) }.let { null }
            else -> null
        }
    }

    private companion object {
        private val JSON: JsonMapper = JsonMapper.builder().build()
    }
}
