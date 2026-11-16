package com.feurstagram.patches.network

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.feurstagram.patches.messages_stories.addBridge
import com.feurstagram.patches.messages_stories.params
import com.feurstagram.patches.shared.Constants.COMPATIBILITY_INSTAGRAM
import com.feurstagram.patches.shared.Constants.EXTENSION

private const val BLOCK_CLASS = "Lcom/feurstagram/extension/Block;"
private const val RESPONSE_CLASS = "Lcom/feurstagram/extension/ResponseFilter;"

// TigonServiceLayer is Instagram's network layer; the class name and the
// startRequest method are not obfuscated and stable across releases, so they
// anchor the patch without version-specific names.
//
// Instagram 451 turned startRequest into a Systrace wrapper and moved its body
// into startRequestInternal, so the name is matched as a prefix and the method
// that actually reads the request URI is the one picked.
internal object TigonStartRequestFingerprint : Fingerprint(
    definingClass = "Lcom/instagram/api/tigon/TigonServiceLayer;",
    custom = { method, _ ->
        method.name.startsWith("startRequest") &&
            method.implementation?.instructions?.any { it.isUriLoad() } == true
    },
)

// Tigon's per-request callback dispatcher: this method hands each body chunk,
// already downloaded, to the request's callbacks. Matched by its diagnostic
// markers and signature; its sibling lifecycle methods (response started,
// complete, failed) are then found structurally in the same class, by the
// callback they forward to. No obfuscated identifier is hardcoded.
internal object ResponseBodyDispatcherFingerprint : Fingerprint(
    strings = listOf("RequestCallbackDispatcher.interceptors", "RequestCallbackDispatcher.callback"),
    returnType = "V",
    custom = { method, _ ->
        method.parameterTypes.size == 2 &&
            method.parameterTypes.last().toString() == "Ljava/nio/ByteBuffer;"
    },
)

private fun Instruction.isUriLoad() =
    opcode == Opcode.IGET_OBJECT &&
        ((this as? ReferenceInstruction)?.reference as? FieldReference)?.type == "Ljava/net/URI;"

private fun MutableMethod.calls(name: String) = instructions.any {
    ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name == name
}

/**
 * Hidden surfaces keep Instagram's native requests: their successful responses
 * are filtered on arrival by `ResponseFilter` (ported from upstream
 * v455-0-0-51-72-1). The request hook stays for the opt-in blocks only
 * (promotions, privacy levels), which `Block.throwIfBlocked` cancels by throwing
 * an IOException that Instagram handles as a network failure.
 */
@Suppress("unused")
val networkBlockPatch = bytecodePatch(
    name = "Content response filtering",
    description = "Keeps Instagram's native requests and empties hidden surfaces once their responses " +
        "arrive. Only the opt-in promotion and privacy blocks cancel requests.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)

    extendWith(EXTENSION)

    execute {
        // --- Request: opt-in blocks only -----------------------------------------

        TigonStartRequestFingerprint.method.apply {
            // The request URI is loaded into a register via an `iget-object` of
            // type java.net.URI inside the request-sending try block. Inject the
            // check right after it so a thrown IOException is caught as a normal
            // network failure.
            val uriLoad = instructions.first { it.isUriLoad() }
            val uriRegister = (uriLoad as OneRegisterInstruction).registerA

            addInstructions(
                uriLoad.location.index + 1,
                "invoke-static/range { v$uriRegister .. v$uriRegister }, " +
                    "$BLOCK_CLASS->throwIfBlocked(Ljava/net/URI;)V",
            )
        }

        // --- Response: filter hidden surfaces on arrival --------------------------

        val body = ResponseBodyDispatcherFingerprint.method
        val dispatcher = mutableClassDefBy(body.definingClass)
        val requestType = body.params.first()

        // The request's URI field, as TigonServiceLayer reads it.
        val requestUri = TigonStartRequestFingerprint.method.instructions.mapNotNull {
            (it as? ReferenceInstruction)?.reference as? FieldReference
        }.singleOrNull { it.definingClass == requestType && it.type == "Ljava/net/URI;" }
            ?: throw PatchException("Request URI field not found on $requestType")

        val headers = dispatcher.methods.singleOrNull { it.calls("onResponseStarted") }
            ?: throw PatchException("Response-start dispatcher not found")
        if (headers.params.size != 2 || headers.params.last() != requestType) {
            throw PatchException("Response-start dispatcher shape changed")
        }
        val responseType = headers.params.first()
        val response = mutableClassDefBy(responseType)
        val constructor = response.methods.singleOrNull {
            it.name == "<init>" && it.params == listOf("Ljava/lang/String;", "Ljava/util/List;", "I", "I")
        } ?: throw PatchException("Response constructor shape changed")
        // The first int of (String, headers, status, requestId) is the HTTP status:
        // in a non-static method the parameters fill the last registers.
        val statusRegister = constructor.implementation!!.registerCount - 2
        val statusField = constructor.instructions.filter { it.opcode == Opcode.IPUT }.singleOrNull {
            (it as TwoRegisterInstruction).registerA == statusRegister
        }?.let { (it as ReferenceInstruction).reference as FieldReference }
            ?: throw PatchException("Response status field not found")

        val complete = dispatcher.methods.singleOrNull { it.calls("onComplete") }
            ?: throw PatchException("Completion dispatcher not found")
        val failed = dispatcher.methods.singleOrNull { it.calls("onFailed") }
            ?: throw PatchException("Failure dispatcher not found")

        // The two field reads the extension cannot name itself.
        mutableClassDefBy(RESPONSE_CLASS).apply {
            fun replace(name: String, result: String, code: String) {
                val stub = methods.single { it.name == name }
                methods.remove(stub)
                addBridge(name, listOf("Ljava/lang/Object;"), result, 2, code, stub.accessFlags)
            }
            replace(
                "requestUri", "Ljava/net/URI;",
                """
                    check-cast p0, $requestType
                    iget-object v0, p0, $requestUri
                    return-object v0
                """,
            )
            replace(
                "responseStatus", "I",
                """
                    check-cast p0, $responseType
                    iget v0, p0, $statusField
                    return v0
                """,
            )
        }

        headers.addInstructions(
            0,
            "invoke-static/range { p0 .. p2 }, $RESPONSE_CLASS->onResponse" +
                "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V",
        )
        body.addInstructions(
            0,
            """
                invoke-static/range { p0 .. p2 }, $RESPONSE_CLASS->onBody(Ljava/lang/Object;Ljava/lang/Object;Ljava/nio/ByteBuffer;)Ljava/nio/ByteBuffer;
                move-result-object p2
            """.trimIndent(),
        )
        complete.addInstructions(
            0,
            "invoke-static/range { p0 .. p0 }, $RESPONSE_CLASS->onComplete(Ljava/lang/Object;)V",
        )
        failed.addInstructions(
            0,
            "invoke-static/range { p0 .. p0 }, $RESPONSE_CLASS->onError(Ljava/lang/Object;)V",
        )
    }
}
