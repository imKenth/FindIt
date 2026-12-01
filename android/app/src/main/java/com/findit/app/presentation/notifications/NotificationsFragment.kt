package com.findit.app.presentation.notifications

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.findit.app.R
import com.findit.app.databinding.FragmentNotificationsBinding
import com.findit.app.di.AppModule
import kotlinx.coroutines.launch

class NotificationsFragment : Fragment() {

    private var _binding: FragmentNotificationsBinding? = null
    private val binding get() = _binding!!
    private val viewModel: NotificationsViewModel by viewModels {
        object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return NotificationsViewModel(AppModule.messagingRepository) as T
            }
        }
    }
    private lateinit var adapter: NotificationsAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentNotificationsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.backButton.setOnClickListener {
            findNavController().popBackStack()
        }

        setupRecyclerView()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.notifications.collect { notifications ->
                    adapter.submitList(notifications)
                    val unreadCount = notifications.count { !it.read }
                    binding.unreadCountCard.isVisible = unreadCount > 0
                    binding.unreadCountText.text = "$unreadCount new"
                    binding.emptyState.isVisible = notifications.isEmpty()
                    binding.notificationsRecyclerView.isVisible = notifications.isNotEmpty()
                }
            }
        }
    }

    private fun setupRecyclerView() {
        adapter = NotificationsAdapter { notif ->
            viewModel.markRead(notif.id)
            if (!notif.conversationId.isNullOrBlank()) {
                findNavController().navigate(
                    R.id.action_notificationsFragment_to_chatFragment,
                    bundleOf(
                        "conversationId" to notif.conversationId,
                        "claimId" to notif.claimId.orEmpty()
                    )
                )
            } else {
                notif.itemId?.let {
                    findNavController().navigate(
                        R.id.action_notificationsFragment_to_itemDetailsFragment,
                        bundleOf("itemId" to it)
                    )
                }
            }
        }
        binding.notificationsRecyclerView.layoutManager = LinearLayoutManager(context)
        binding.notificationsRecyclerView.adapter = adapter
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
