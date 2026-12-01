package com.findit.app.presentation.lost

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doOnTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import coil.load
import com.findit.app.R
import com.findit.app.databinding.FragmentReportLostBinding
import com.findit.app.domain.model.ItemCategory
import com.findit.app.domain.model.ItemDates
import com.findit.app.domain.model.ItemType
import com.findit.app.presentation.auth.AuthViewModel
import com.findit.app.presentation.report.ItemMatchAdapter
import com.findit.app.presentation.report.MatchUiState
import com.findit.app.presentation.report.ReportState
import com.findit.app.presentation.report.ReportViewModel
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch

class ReportLostFragment : Fragment() {

    private var _binding: FragmentReportLostBinding? = null
    private val binding get() = _binding!!
    private var selectedImageUri: Uri? = null
    private var selectedDateMillis: Long? = null
    private lateinit var matchesAdapter: ItemMatchAdapter

    private val imagePicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (_binding == null) return@registerForActivityResult
        selectedImageUri = uri
        binding.photoPreview.isVisible = uri != null
        if (uri != null) {
            binding.photoPreview.load(uri)
            binding.photoButton.text = getString(R.string.change_photo)
        } else {
            binding.photoButton.text = getString(R.string.add_photo)
        }
    }

    private val authViewModel: AuthViewModel by viewModels {
        object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return AuthViewModel(com.findit.app.di.AppModule.authRepository) as T
            }
        }
    }

    private val reportViewModel: ReportViewModel by viewModels {
        object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return ReportViewModel(com.findit.app.di.AppModule.itemRepository) as T
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentReportLostBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (savedInstanceState != null && savedInstanceState.containsKey(KEY_DATE_MILLIS)) {
            selectedDateMillis = savedInstanceState.getLong(KEY_DATE_MILLIS).takeIf { it > 0L }
        }
        if (savedInstanceState != null && savedInstanceState.containsKey(KEY_IMAGE_URI)) {
            selectedImageUri = savedInstanceState
                .getString(KEY_IMAGE_URI)
                ?.takeIf(String::isNotBlank)
                ?.toUri()
        }

        setupCategoryDropdown()
        setupDatePicker()
        restorePhotoPreview()
        setupMatching()

        binding.backButton.setOnClickListener {
            findNavController().popBackStack()
        }
        binding.closeButton.setOnClickListener {
            findNavController().popBackStack()
        }

        binding.submitButton.setOnClickListener {
            submitReport()
        }

        binding.photoButton.setOnClickListener {
            imagePicker.launch("image/*")
        }

        binding.backToHomeButton.setOnClickListener {
            findNavController().popBackStack()
        }

        observeState()
    }

    private fun setupCategoryDropdown() {
        val categories = ItemCategory.entries.map { it.name.replace("_", " ") }
        val adapter = ArrayAdapter(
            requireContext(),
            android.R.layout.simple_dropdown_item_1line,
            categories
        )
        binding.categoryDropdown.setAdapter(adapter)
    }

    private fun setupDatePicker() {
        if (selectedDateMillis == null) {
            selectedDateMillis = ItemDates.todayMillis()
        }
        binding.dateEditText.setText(ItemDates.formatDate(selectedDateMillis))
        binding.dateEditText.setOnClickListener { showDatePicker() }
    }

    private fun showDatePicker() {
        if (parentFragmentManager.isStateSaved) return

        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(R.string.select_date_lost)
            .setSelection(selectedDateMillis ?: ItemDates.todayMillis())
            .build()

        picker.addOnPositiveButtonClickListener { selection ->
            selectedDateMillis = selection
            binding.dateEditText.setText(ItemDates.formatDate(selection))
            updateMatchQuery()
        }
        picker.show(parentFragmentManager, DATE_PICKER_TAG)
    }

    private fun restorePhotoPreview() {
        selectedImageUri?.let { uri ->
            binding.photoPreview.isVisible = true
            binding.photoPreview.load(uri)
            binding.photoButton.text = getString(R.string.change_photo)
        }
    }

    private fun setupMatching() {
        matchesAdapter = ItemMatchAdapter { match ->
            findNavController().navigate(
                R.id.action_reportLostFragment_to_itemDetailsFragment,
                bundleOf("itemId" to match.item.id)
            )
        }
        binding.matchesRecyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.matchesRecyclerView.isNestedScrollingEnabled = false
        binding.matchesRecyclerView.adapter = matchesAdapter
        binding.matchRetryButton.setOnClickListener { reportViewModel.retryMatches() }

        listOf<TextView>(
            binding.nameEditText,
            binding.categoryDropdown,
            binding.locationEditText,
            binding.dateEditText,
            binding.descriptionEditText
        ).forEach { field ->
            field.doOnTextChanged { _, _, _, _ -> updateMatchQuery() }
        }

        updateMatchQuery()
        observeMatches()
    }

    private fun updateMatchQuery() {
        reportViewModel.updateMatchQuery(
            name = binding.nameEditText.text.toString(),
            category = binding.categoryDropdown.text.toString(),
            location = binding.locationEditText.text.toString(),
            date = binding.dateEditText.text.toString(),
            dateMillis = selectedDateMillis,
            description = binding.descriptionEditText.text.toString(),
            type = ItemType.LOST,
            excludeReportedById = FirebaseAuth.getInstance().currentUser?.email
        )
    }

    private fun observeMatches() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                reportViewModel.matchState.collect { state ->
                    renderMatchState(state)
                }
            }
        }
    }

    private fun renderMatchState(state: MatchUiState) {
        binding.matchSection.isVisible = state !is MatchUiState.Idle
        binding.matchLoading.isVisible = state is MatchUiState.Loading
        binding.matchesRecyclerView.isVisible = state is MatchUiState.Results
        binding.matchDisclaimer.isVisible = state is MatchUiState.Results
        binding.matchRetryButton.isVisible = state is MatchUiState.Error
        binding.matchStateText.isVisible =
            state is MatchUiState.Empty || state is MatchUiState.Error

        when (state) {
            MatchUiState.Idle -> matchesAdapter.submitList(emptyList())
            MatchUiState.Loading -> {
                binding.matchLoading.contentDescription = getString(R.string.match_loading)
                matchesAdapter.submitList(emptyList())
            }
            MatchUiState.Empty -> {
                binding.matchStateText.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.gray_500)
                )
                binding.matchStateText.text = getString(R.string.match_empty)
                matchesAdapter.submitList(emptyList())
            }
            is MatchUiState.Error -> {
                binding.matchStateText.setTextColor(
                    ContextCompat.getColor(requireContext(), R.color.red_600)
                )
                binding.matchStateText.text = if (state.message.isBlank()) {
                    getString(R.string.match_error)
                } else {
                    getString(R.string.match_error_with_message, state.message)
                }
                matchesAdapter.submitList(emptyList())
            }
            is MatchUiState.Results -> {
                matchesAdapter.submitList(state.matches)
            }
        }
    }

    private fun submitReport() {
        val name = binding.nameEditText.text.toString()
        val category = binding.categoryDropdown.text.toString()
        val location = binding.locationEditText.text.toString()
        val date = binding.dateEditText.text.toString()
        val time = binding.timeEditText.text.toString()
        val description = binding.descriptionEditText.text.toString()

        if (name.isBlank() || location.isBlank()) {
            binding.reportErrorText.text = getString(R.string.report_required_fields)
            binding.reportErrorText.isVisible = true
            return
        }

        val finalCategory = category.ifBlank { "Other" }
        val finalDesc = description.ifBlank { "No detailed description provided." }
        val dateMillis = selectedDateMillis ?: ItemDates.parseToEpochMillis(date)
        val finalDate = ItemDates.formatDate(dateMillis) ?: date

        viewLifecycleOwner.lifecycleScope.launch {
            val firebaseUser = FirebaseAuth.getInstance().currentUser
            val user = authViewModel.currentUser.value
            val userEmail = firebaseUser?.email ?: user?.email ?: "user@school.edu"
            val userName = firebaseUser?.displayName ?: user?.name ?: userEmail.substringBefore("@")

            reportViewModel.reportItem(
                name = name,
                category = finalCategory,
                location = location,
                date = finalDate,
                time = time.ifBlank { null },
                description = finalDesc,
                type = ItemType.LOST,
                reportedBy = userName,
                reportedById = userEmail,
                imageUri = selectedImageUri,
                dateMillis = dateMillis
            )
        }
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                reportViewModel.reportState.collect { state ->
                    handleReportState(state)
                }
            }
        }
    }

    private fun handleReportState(state: ReportState) {
        when (state) {
            is ReportState.Loading -> {
                binding.submitButton.isEnabled = false
                binding.reportErrorText.isVisible = false
            }
            is ReportState.Success -> {
                binding.successOverlay.isVisible = true
            }
            is ReportState.Error -> {
                binding.submitButton.isEnabled = true
                binding.reportErrorText.text = state.message
                binding.reportErrorText.isVisible = true
            }
            is ReportState.Idle -> {
                binding.submitButton.isEnabled = true
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        selectedDateMillis?.let { outState.putLong(KEY_DATE_MILLIS, it) }
        selectedImageUri?.let { outState.putString(KEY_IMAGE_URI, it.toString()) }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        const val DATE_PICKER_TAG = "lost_date_picker"
        const val KEY_DATE_MILLIS = "lost_date_millis"
        const val KEY_IMAGE_URI = "lost_image_uri"
    }
}
