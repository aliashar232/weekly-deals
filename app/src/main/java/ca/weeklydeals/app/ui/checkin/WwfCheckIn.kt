package ca.weeklydeals.app.ui.checkin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import ca.weeklydeals.app.R
import ca.weeklydeals.app.data.checkin.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

enum class IntakeStep { Consent, Question, Crisis, Contact, Review, Sent }
class WwfIntakeViewModel : ViewModel() {
    var step by mutableStateOf(IntakeStep.Consent)
    var question by mutableIntStateOf(1)
    var answers by mutableStateOf(emptyMap<Int, Answer>()); private set
    var contact by mutableStateOf(SafeContact(SafeContact.Mode.NONE))
    var editing by mutableStateOf(false)
    var sending by mutableStateOf(false); private set
    var confirmationUnknown by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set
    fun answer(value: Answer) {
        answers = answers + (question to value)
        if (question <= 3 && value == Answer.YES) step = IntakeStep.Crisis else advance()
    }
    fun advance() {
        if (editing) { editing = false; step = IntakeStep.Review }
        else if (question == 10) step = IntakeStep.Contact
        else { question++; step = IntakeStep.Question }
    }
    fun showOffline() { failed = true }
    suspend fun submit(repo: IntakeRepository, existingId: String?, accepted: suspend (String,List<PlanCard>) -> Unit) {
        if (sending || confirmationUnknown || step != IntakeStep.Review) return
        sending = true
        try {
            val rules = SafetyRules.evaluate(answers)
            val id = if (existingId == null) repo.submit(answers, rules, contact).id
                else { checkNotNull(repo.updateSafeContact(existingId, contact)); existingId }
            answers = emptyMap(); contact = SafeContact(SafeContact.Mode.NONE)
            step = IntakeStep.Sent; failed = false
            accepted(id, if (existingId == null) rules.cards else emptyList())
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            confirmationUnknown = true; failed = true
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
        finally { sending = false }
    }
}

@Composable
fun WwfCheckIn(repo: IntakeRepository, existingId: String?, onAccepted: suspend (String,List<PlanCard>) -> Unit,
               onFinish: () -> Unit, onHelp: () -> Unit, modifier: Modifier = Modifier) {
    // The composition belongs to one unlocked session. Rotation or exit can discard unsent answers.
    val vm = remember(repo, existingId) { WwfIntakeViewModel().apply { if (existingId != null) step = IntakeStep.Contact } }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val connection = remember(context) { context.getSystemService(android.net.ConnectivityManager::class.java) }
    val questions = stringArrayResource(R.array.wwf_questions)
    Column(modifier) {
        OutlinedButton(onClick = onHelp, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wwf_help_now)) }
        LazyColumn(contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { when (vm.step) {
                IntakeStep.Consent -> {
                    Text(stringResource(R.string.wwf_consent))
                    Button(onClick = { vm.step = IntakeStep.Question }) { Text(stringResource(R.string.wwf_start)) }
                }
                IntakeStep.Question -> {
                    Text(stringResource(R.string.wwf_progress,vm.question))
                    Text(questions[vm.question-1],style=MaterialTheme.typography.titleLarge)
                    Answer.entries.forEachIndexed { i, answer ->
                        Button(onClick = { vm.answer(answer) }, modifier = Modifier.fillMaxWidth().heightIn(min=58.dp)) {
                            Text(stringArrayResource(R.array.wwf_answers)[i])
                        }
                    }
                }
                IntakeStep.Crisis -> {
                    CrisisCard(vm.question == 1)
                    Button(onClick = vm::advance) { Text(stringResource(R.string.wwf_continue)) }
                }
                IntakeStep.Contact -> {
                    Text(stringResource(R.string.wwf_contact_title))
                    SafeContact.Mode.entries.forEachIndexed { i, mode ->
                        FilterChip(selected = vm.contact.mode == mode, onClick = { vm.contact = SafeContact(mode) },
                            label = { Text(stringArrayResource(R.array.wwf_modes)[i]) })
                    }
                    val ct = vm.contact
                    if (ct.mode == SafeContact.Mode.CALL_TEXT) {
                        OutlinedTextField(ct.phone.orEmpty(), { vm.contact = ct.copy(phone=it.take(32)) },label={Text(stringResource(R.string.wwf_phone))})
                        OutlinedTextField(ct.safeTimes.orEmpty(), { vm.contact = ct.copy(safeTimes=it.take(120)) },label={Text(stringResource(R.string.wwf_times))})
                    }
                    if (ct.mode == SafeContact.Mode.CODE_WORD) OutlinedTextField(ct.codeWord.orEmpty(),{vm.contact=ct.copy(codeWord=it.take(40))},label={Text(stringResource(R.string.wwf_word))})
                    val ready = when(ct.mode) {
                        SafeContact.Mode.NONE -> true
                        SafeContact.Mode.CALL_TEXT -> !ct.phone.isNullOrBlank() && !ct.safeTimes.isNullOrBlank()
                        SafeContact.Mode.CODE_WORD -> !ct.codeWord.isNullOrBlank()
                    }
                    Button(enabled=ready,onClick={vm.step=IntakeStep.Review}) { Text(stringResource(R.string.wwf_review)) }
                }
                IntakeStep.Review -> {
                    if(existingId == null) questions.forEachIndexed { i,q ->
                        TextButton(enabled=!vm.sending,onClick={vm.question=i+1; vm.editing=true; vm.step=IntakeStep.Question}) {
                            Text(q+" — "+stringArrayResource(R.array.wwf_answers)[(vm.answers[i+1]?:Answer.SKIP).ordinal])
                        }
                    }
                    TextButton(enabled=!vm.sending,onClick={vm.step=IntakeStep.Contact}) {
                        Text(listOfNotNull(stringArrayResource(R.array.wwf_modes)[vm.contact.mode.ordinal],vm.contact.phone,vm.contact.safeTimes,vm.contact.codeWord).joinToString(" · "))
                    }
                    if(vm.failed) Text(stringResource(if(vm.confirmationUnknown) R.string.wwf_unconfirmed else R.string.wwf_pending))
                    Button(enabled = !vm.sending && !vm.confirmationUnknown, onClick = {
                        val online = connection?.getNetworkCapabilities(connection.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                        if (online) scope.launch { vm.submit(repo,existingId,onAccepted) } else vm.showOffline()
                    }) {
                        Text(stringResource(if(vm.failed) R.string.wwf_retry else R.string.wwf_send))
                    }
                }
                IntakeStep.Sent -> {
                    Text(stringResource(R.string.wwf_sent))
                    Button(onClick=onFinish) { Text(stringResource(R.string.wwf_continue)) }
                }
            } }
        }
    }
}
