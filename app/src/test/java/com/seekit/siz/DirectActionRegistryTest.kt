package com.seekit.siz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectActionRegistryTest {

    private fun paperRingsChain() = ActionChain(listOf(
        DirectActionRegistry.youtubeSearch("paper rings", YoutubeSearchMode.COPY_LINK),
        DirectActionRegistry.verifyClipboard(expectedContains = "youtube"),
        DirectActionRegistry.whatsappOpenChat("Krishna Raj"),
        DirectActionRegistry.whatsappSend("\$clipboard"),
    ))

    private fun errorsOf(chain: ActionChain, initial: Set<String> = emptySet()): List<ChainError> =
        (DirectActionRegistry.validate(chain, initial) as ChainValidation.Invalid).errors

    // ------------------------------------------------------------- new actions

    @Test fun newActionsAreRegisteredWithContracts() {
        val youtube = DirectActionRegistry.get("youtube_search")!!
        assertEquals(listOf("query", "mode"), youtube.params.map { it.name })
        assertEquals(listOf("play", "copy_link"), youtube.param("mode")!!.allowedValues)
        assertEquals(Confirmation.NONE, youtube.confirmation)
        assertTrue(youtube.precondition.isNotBlank())
        assertTrue(youtube.postcondition.contains("\$clipboard"))
        assertTrue(youtube.verify.isNotBlank())

        val verify = DirectActionRegistry.get("verify_clipboard")!!
        assertFalse(verify.param("expected_contains")!!.required)

        assertEquals(listOf("contact"),
            DirectActionRegistry.get("whatsapp_open_chat")!!.params.map { it.name })

        val send = DirectActionRegistry.get("whatsapp_send")!!
        assertEquals(listOf("text"), send.params.map { it.name })
        assertEquals(Confirmation.STOP_BEFORE_COMMIT, send.confirmation)
    }

    @Test fun everyEntryHasAContractAndUniqueName() {
        assertEquals(DirectActionRegistry.entries.size, DirectActionRegistry.names.size)
        for (entry in DirectActionRegistry.entries) {
            assertTrue(entry.name, entry.precondition.isNotBlank())
            assertTrue(entry.name, entry.postcondition.isNotBlank())
            assertTrue(entry.name, entry.verify.isNotBlank())
            assertEquals(entry.name, entry.params.size, entry.params.map { it.name }.distinct().size)
            for (param in entry.params) {
                if (param.type == ParamType.ENUM) {
                    assertTrue("${entry.name}.${param.name}", param.allowedValues.isNotEmpty())
                }
            }
        }
    }

    // ------------------------------------------------------------ chain model

    @Test fun paperRingsChainIsRepresentableAndValid() {
        assertEquals(ChainValidation.Valid, DirectActionRegistry.validate(paperRingsChain()))
    }

    @Test fun plannerMayComposeRegistryActionsOnly() {
        val errors = errorsOf(ActionChain(listOf(ActionInvocation("run_shell", mapOf("cmd" to "id")))))
        assertEquals(listOf(ChainErrorCode.UNKNOWN_ACTION), errors.map { it.code })
        // Control verbs end a chain; they are not composable actions.
        assertEquals(ChainErrorCode.UNKNOWN_ACTION,
            errorsOf(ActionChain(listOf(ActionInvocation("done")))).single().code)
    }

    @Test fun missingUnknownBlankAndBadlyTypedParamsAreRejected() {
        assertEquals(ChainErrorCode.MISSING_PARAM, errorsOf(ActionChain(listOf(
            ActionInvocation("youtube_search", mapOf("query" to "paper rings"))))).single().code)
        assertEquals(ChainErrorCode.UNKNOWN_PARAM, errorsOf(ActionChain(listOf(
            ActionInvocation("whatsapp_open_chat", mapOf("contact" to "Krishna Raj", "number" to "123"))))
        ).single().code)
        assertEquals(ChainErrorCode.BLANK_PARAM, errorsOf(ActionChain(listOf(
            DirectActionRegistry.whatsappOpenChat("  ")))).single().code)
        assertEquals(ChainErrorCode.INVALID_ENUM_VALUE, errorsOf(ActionChain(listOf(
            ActionInvocation("youtube_search", mapOf("query" to "x", "mode" to "download"))))).single().code)
        assertEquals(ChainErrorCode.INVALID_INTEGER, errorsOf(ActionChain(listOf(
            ActionInvocation("brightness", mapOf("percent" to "bright"))))).single().code)
        assertEquals(ChainErrorCode.INVALID_BOOLEAN, errorsOf(ActionChain(listOf(
            ActionInvocation("torch", mapOf("enabled" to "yes"))))).single().code)
    }

    @Test fun emptyAndOversizedChainsAreRejected() {
        assertEquals(ChainErrorCode.EMPTY_CHAIN,
            errorsOf(ActionChain(emptyList())).single().code)
        val oversized = ActionChain(List(DirectActionRegistry.MAX_CHAIN_STEPS + 1) {
            ActionInvocation("back")
        })
        assertTrue(errorsOf(oversized).any { it.code == ChainErrorCode.TOO_MANY_STEPS })
    }

    @Test fun clipboardVariableNeedsACopyStepBeforeUse() {
        // mode=play binds nothing, so $clipboard is unbound even after youtube_search.
        val playThenSend = ActionChain(listOf(
            DirectActionRegistry.youtubeSearch("paper rings", YoutubeSearchMode.PLAY),
            DirectActionRegistry.whatsappOpenChat("Krishna Raj"),
            DirectActionRegistry.whatsappSend("\$clipboard"),
        ))
        assertEquals(listOf(ChainErrorCode.UNBOUND_VARIABLE), errorsOf(playThenSend).map { it.code })

        // verify_clipboard alone binds it (user may have copied the link themselves).
        val verifyThenSend = ActionChain(listOf(
            DirectActionRegistry.verifyClipboard(),
            DirectActionRegistry.whatsappOpenChat("Krishna Raj"),
            DirectActionRegistry.whatsappSend("here: \$clipboard"),
        ))
        assertEquals(ChainValidation.Valid, DirectActionRegistry.validate(verifyThenSend))

        // Or the caller declares it already bound.
        assertEquals(ChainValidation.Valid, DirectActionRegistry.validate(
            ActionChain(listOf(
                DirectActionRegistry.whatsappOpenChat("Krishna Raj"),
                DirectActionRegistry.whatsappSend("\$clipboard"),
            )),
            initialVariables = setOf("clipboard"),
        ))
    }

    @Test fun whatsappSendNeedsAnOpenChatFirst() {
        val errors = errorsOf(ActionChain(listOf(DirectActionRegistry.whatsappSend("hello"))))
        assertEquals(listOf(ChainErrorCode.PRECONDITION_UNMET), errors.map { it.code })
    }

    // ------------------------------------------------------- receipts / replan

    private fun verified(index: Int, action: String, outputs: Map<String, String> = emptyMap()) =
        ActionReceipt(index, action, ReceiptStatus.VERIFIED, outputs = outputs)

    private fun failed(index: Int, action: String, retryable: Boolean = true) =
        ActionReceipt(index, action, ReceiptStatus.FAILED, detail = "nope", retryable = retryable)

    @Test fun verifiedReceiptsAdvanceAndComplete() {
        val chain = paperRingsChain()
        assertEquals(ReplanDecision.CONTINUE,
            DirectActionRegistry.decideAfterReceipts(chain, emptyList()).decision)
        assertEquals(0, DirectActionRegistry.decideAfterReceipts(chain, emptyList()).nextStepIndex)

        val done = listOf(
            verified(0, "youtube_search", mapOf("clipboard" to "https://youtu.be/abc")),
            verified(1, "verify_clipboard", mapOf("clipboard" to "https://youtu.be/abc")),
            verified(2, "whatsapp_open_chat"),
            verified(3, "whatsapp_send"),
        )
        assertEquals(ReplanDecision.COMPLETE,
            DirectActionRegistry.decideAfterReceipts(chain, done, confirmedSteps = setOf(3)).decision)
    }

    @Test fun whatsappSendStopsForConfirmationBeforeCommitting() {
        val chain = paperRingsChain()
        val upToChat = listOf(
            verified(0, "youtube_search", mapOf("clipboard" to "https://youtu.be/abc")),
            verified(1, "verify_clipboard"),
            verified(2, "whatsapp_open_chat"),
        )
        val outcome = DirectActionRegistry.decideAfterReceipts(chain, upToChat)
        assertEquals(ReplanDecision.AWAIT_CONFIRMATION, outcome.decision)
        assertEquals(3, outcome.nextStepIndex)

        assertEquals(ReplanDecision.CONTINUE, DirectActionRegistry.decideAfterReceipts(
            chain, upToChat, confirmedSteps = setOf(3)).decision)
    }

    @Test fun committingWithoutConfirmationIsAProtocolViolation() {
        val chain = paperRingsChain()
        val receipts = listOf(
            verified(0, "youtube_search"), verified(1, "verify_clipboard"),
            verified(2, "whatsapp_open_chat"), verified(3, "whatsapp_send"),
        )
        // No confirmedSteps: the send verified without the user ever confirming.
        assertEquals(ReplanDecision.STOP,
            DirectActionRegistry.decideAfterReceipts(chain, receipts).decision)
    }

    @Test fun failedReceiptReplansUntilBudgetSpent() {
        val chain = paperRingsChain()
        val receipts = listOf(failed(0, "youtube_search"))
        val replan = DirectActionRegistry.decideAfterReceipts(chain, receipts, replansUsed = 0)
        assertEquals(ReplanDecision.REPLAN, replan.decision)
        assertEquals(0, replan.nextStepIndex)
        assertEquals(ReplanDecision.REPLAN,
            DirectActionRegistry.decideAfterReceipts(chain, receipts, replansUsed = 1).decision)
        assertEquals(ReplanDecision.STOP,
            DirectActionRegistry.decideAfterReceipts(chain, receipts, replansUsed = 2).decision)
    }

    @Test fun unretryableFailureAndMismatchedReceiptsStop() {
        val chain = paperRingsChain()
        assertEquals(ReplanDecision.STOP, DirectActionRegistry.decideAfterReceipts(
            chain, listOf(failed(0, "youtube_search", retryable = false))).decision)
        // Receipt for a step the chain does not have at that position.
        assertEquals(ReplanDecision.STOP, DirectActionRegistry.decideAfterReceipts(
            chain, listOf(verified(0, "whatsapp_send"))).decision)
        assertEquals(ReplanDecision.STOP, DirectActionRegistry.decideAfterReceipts(
            chain, listOf(verified(1, "verify_clipboard"))).decision)
    }

    @Test fun variablesComeFromVerifiedReceiptsOnlyAndResolve() {
        val receipts = listOf(
            verified(0, "youtube_search", mapOf("clipboard" to "https://youtu.be/abc")),
            failed(1, "verify_clipboard"),
        )
        val variables = DirectActionRegistry.boundVariables(receipts)
        assertEquals("https://youtu.be/abc", variables["clipboard"])
        assertEquals(mapOf("text" to "link: https://youtu.be/abc"),
            DirectActionRegistry.resolveArgs(
                DirectActionRegistry.whatsappSend("link: \$clipboard"), variables))
        // Unbound variables never resolve to a literal "$clipboard" send.
        assertNull(DirectActionRegistry.resolveArgs(
            DirectActionRegistry.whatsappSend("\$clipboard"), emptyMap()))
    }

    // ------------------------------------------------------------- projections

    @Test fun plannerSurfaceCoversLegacyAllowedActionsPlusNewOnes() {
        // PlannerClient.ALLOWED_ACTIONS as of this registry's introduction.
        val legacyAllowed = setOf(
            "open_app", "tap", "long_press", "type_text", "submit", "scroll_down", "scroll_up",
            "swipe_up", "swipe_down", "swipe_left", "swipe_right", "back", "home", "recents",
            "notifications", "quick_settings", "done", "ask_user", "answer", "play_media", "search_app",
            "navigate", "dial", "sms", "whatsapp", "telegram", "email", "set_alarm", "set_timer",
            "open_url", "camera", "settings", "web_search", "play_store_search", "calendar_event",
            "share_text", "media_control", "volume", "screenshot", "lock_screen",
        )
        assertTrue(DirectActionRegistry.plannerAllowedNames.containsAll(legacyAllowed))
        assertEquals(
            legacyAllowed + setOf("youtube_search", "google_search", "verify_clipboard", "whatsapp_open_chat", "whatsapp_send", "create_artifact"),
            DirectActionRegistry.plannerAllowedNames,
        )
    }

    @Test fun voiceCommandsProjectIntoValidInvocations() {
        val commands = listOf(
            VoiceCommand.OpenApp("YouTube"), VoiceCommand.Tap("Search"),
            VoiceCommand.LongPress("Video"), VoiceCommand.TypeText("paper rings"),
            VoiceCommand.Swipe(SwipeDirection.LEFT), VoiceCommand.Wait(500),
            VoiceCommand.Submit, VoiceCommand.ScrollDown, VoiceCommand.ScrollUp,
            VoiceCommand.Back, VoiceCommand.Home, VoiceCommand.Recents,
            VoiceCommand.Notifications, VoiceCommand.QuickSettings,
            VoiceCommand.Screenshot, VoiceCommand.LockScreen,
        )
        for (command in commands) {
            val invocation = DirectActionRegistry.fromVoiceCommand(command)!!
            assertEquals("$command -> $invocation", ChainValidation.Valid,
                DirectActionRegistry.validate(ActionChain(listOf(invocation))))
        }
        assertNull(DirectActionRegistry.fromVoiceCommand(VoiceCommand.Question("what time is it")))
        assertEquals(ActionInvocation("swipe", mapOf("direction" to "left")),
            DirectActionRegistry.fromVoiceCommand(VoiceCommand.Swipe(SwipeDirection.LEFT)))
    }

    @Test fun directActionsProjectIntoValidInvocations() {
        val actions = listOf(
            DirectAction.PlayMedia("paper rings", "youtube"),
            DirectAction.PlayMedia("paper rings"),
            DirectAction.Search("paper rings", "youtube"),
            DirectAction.Search("paper rings"),
            DirectAction.Navigate("home"),
            DirectAction.Dial("+919999999999"),
            DirectAction.Sms("+919999999999", "hi"),
            DirectAction.WhatsApp("+919999999999", "hi"),
            DirectAction.Telegram("krishna", "hi"),
            DirectAction.InstagramProfile("vinayakraj.dev"),
            DirectAction.Email("a@b.com", "subject", "body"),
            DirectAction.SetAlarm(7, 30),
            DirectAction.SetTimer(600),
            DirectAction.OpenUrl("https://example.com"),
            DirectAction.Camera(video = true),
            DirectAction.OpenSettings("wifi"),
            DirectAction.OpenSettings(""),
            DirectAction.ControlMedia(MediaControl.NEXT),
            DirectAction.AdjustVolume(VolumeControl.MUTE),
            DirectAction.Audio(AudioCommand.SetPercent(50)),
            DirectAction.Audio(AudioCommand.StepPercent(-10)),
            DirectAction.Audio(AudioCommand.Mute(true)),
            DirectAction.Audio(AudioCommand.Ringer(AudioCommand.RingerMode.VIBRATE)),
            DirectAction.CalendarEvent("dentist"),
            DirectAction.ShareText("hello"),
            DirectAction.PlayStoreSearch("notion"),
        )
        for (action in actions) {
            val invocation = DirectActionRegistry.fromDirectAction(action)
            assertEquals("$action -> $invocation", ChainValidation.Valid,
                DirectActionRegistry.validate(ActionChain(listOf(invocation))))
        }
        assertEquals(ActionInvocation("set_alarm", mapOf("time" to "07:30")),
            DirectActionRegistry.fromDirectAction(DirectAction.SetAlarm(7, 30)))
    }

    @Test fun extensionCommandsProjectIntoValidInvocations() {
        val commands = listOf(
            ExtensionCommand.AppInfo("WhatsApp"),
            ExtensionCommand.Call("Krishna Raj", simSlot = 1),
            ExtensionCommand.Call("Krishna Raj"),
            ExtensionCommand.Brightness(60),
            ExtensionCommand.Rotation(true),
            ExtensionCommand.Torch(false),
            ExtensionCommand.Battery,
            ExtensionCommand.Notifications(summarize = true),
            ExtensionCommand.Reply("Krishna Raj", "on my way"),
            ExtensionCommand.Screen("Hindi"),
            ExtensionCommand.Screen(),
        )
        for (command in commands) {
            val invocation = DirectActionRegistry.fromExtensionCommand(command)
            assertEquals("$command -> $invocation", ChainValidation.Valid,
                DirectActionRegistry.validate(ActionChain(listOf(invocation))))
        }
    }

    @Test fun plannerCatalogListsNewActionsAndConfirmation() {
        val catalog = DirectActionRegistry.plannerCatalog()
        assertTrue(catalog.contains("youtube_search(query: text, mode: play|copy_link)"))
        assertTrue(catalog.contains("produces \$clipboard when mode=copy_link"))
        assertTrue(catalog.contains("verify_clipboard(expected_contains: text (optional))"))
        assertTrue(catalog.contains("whatsapp_open_chat(contact: text)"))
        assertTrue(catalog.contains("whatsapp_send(text: text)"))
        assertTrue(catalog.contains("stops for user confirmation before committing"))
        // Local-only actions are not offered to the planner.
        assertFalse(catalog.contains("brightness("))
        assertFalse(catalog.contains("torch("))
    }
}
