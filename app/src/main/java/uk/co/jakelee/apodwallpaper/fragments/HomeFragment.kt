package uk.co.jakelee.apodwallpaper.fragments

import android.app.DatePickerDialog
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import io.reactivex.android.schedulers.AndroidSchedulers
import io.reactivex.disposables.Disposable
import io.reactivex.schedulers.Schedulers
import uk.co.jakelee.apodwallpaper.R
import uk.co.jakelee.apodwallpaper.api.ApiClient
import uk.co.jakelee.apodwallpaper.api.ApiWrapper
import uk.co.jakelee.apodwallpaper.helper.CalendarHelper
import uk.co.jakelee.apodwallpaper.helper.ContentHelper
import uk.co.jakelee.apodwallpaper.helper.FileSystemHelper
import uk.co.jakelee.apodwallpaper.helper.PreferenceHelper
import uk.co.jakelee.apodwallpaper.helper.WallpaperHelper
import uk.co.jakelee.apodwallpaper.scheduling.EndpointCheckTimingHelper
import java.util.Calendar
import java.util.concurrent.TimeoutException

class HomeFragment : Fragment() {
    private var disposable: Disposable? = null
    var selectedYear: Int = Calendar.getInstance().get(Calendar.YEAR)
    var selectedMonth: Int = Calendar.getInstance().get(Calendar.MONTH) + 1
    var selectedDay: Int = Calendar.getInstance().get(Calendar.DAY_OF_MONTH)

    private lateinit var backgroundImage: ImageView
    private lateinit var titleBar: TextView
    private lateinit var descriptionBar: TextView
    private lateinit var metadataBar: TextView
    private lateinit var fullscreenButton: ImageView
    private lateinit var shareButton: ImageView
    private lateinit var manuallySetButton: ImageView
    private lateinit var bottomButtonsGroup: View
    private lateinit var metadataGroup: View

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val view = inflater.inflate(R.layout.fragment_main, container, false)
        backgroundImage = view.findViewById(R.id.backgroundImage)
        titleBar = view.findViewById(R.id.titleBar)
        descriptionBar = view.findViewById(R.id.descriptionBar)
        metadataBar = view.findViewById(R.id.metadataBar)
        fullscreenButton = view.findViewById(R.id.fullscreenButton)
        shareButton = view.findViewById(R.id.shareButton)
        manuallySetButton = view.findViewById(R.id.manuallySetButton)
        bottomButtonsGroup = view.findViewById(R.id.bottomButtonsGroup)
        metadataGroup = view.findViewById(R.id.metadataGroup)
        return view
    }

    val dateSetListener = DatePickerDialog.OnDateSetListener { _, year, month, day ->
        hideContent()
        selectedYear = year
        selectedMonth = (month + 1)
        selectedDay = day
        getContent(
            "$selectedYear" + "-" +
                    selectedMonth.toString().padStart(2, '0') + "-" +
                    selectedDay.toString().padStart(2, '0'), false, true
        )
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        hideContent()
        displayContent(PreferenceHelper(requireActivity()).getStringPref(PreferenceHelper.StringPref.last_pulled))
        descriptionBar.setOnClickListener {
            val prefs = PreferenceHelper(requireActivity())
            prefs.setBooleanPref(
                PreferenceHelper.BooleanPref.show_description,
                !prefs.getBooleanPref(PreferenceHelper.BooleanPref.show_description)
            )
            descriptionBar.isSingleLine = !PreferenceHelper(requireActivity()).getBooleanPref(PreferenceHelper.BooleanPref.show_description)
        }
    }

    override fun onResume() {
        super.onResume()
        descriptionBar.isSingleLine = !PreferenceHelper(requireActivity()).getBooleanPref(PreferenceHelper.BooleanPref.show_description)
        if (EndpointCheckTimingHelper.canRecheck(requireActivity())) {
            getContent(EndpointCheckTimingHelper.getLatestDate(), true, true)
        }
    }

    private fun toggleRecheckIfNecessary(menuItem: MenuItem?, enabled: Boolean) = menuItem?.let {
        it.icon!!.alpha = if (enabled) 255 else 100
        it.isEnabled = enabled
    }

    fun getContent(dateString: String, pullingLatest: Boolean, manual: Boolean, menuItem: MenuItem? = null) {
        toggleRecheckIfNecessary(menuItem, false)
        if (!ContentHelper(requireActivity()).getContentData(dateString).isImage || FileSystemHelper(requireActivity())
                .getImagePath(dateString).exists()) {
            displayContent(dateString)
            toggleRecheckIfNecessary(menuItem, true)
        } else {
            disposable = ApiWrapper.downloadContent(requireActivity(), dateString, pullingLatest, manual)
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .doFinally { toggleRecheckIfNecessary(menuItem, true) }
                .subscribe(
                    {
                        updateSelectedDate(it.date)
                        displayContent(it.date)
                    },
                    { handleContentError(it) }
                )
        }
    }

    private fun handleContentError(it: Throwable) {
        val errorString = when (it) {
            is ApiClient.TooManyRequestsException -> getString(R.string.error_quota_hit)
            is TimeoutException -> getString(R.string.error_no_response)
            else -> String.format(getString(R.string.error_generic_retrieval_failure), it.localizedMessage)
        }
        Toast.makeText(activity, errorString, Toast.LENGTH_SHORT).show()
    }

    private fun updateSelectedDate(dateString: String) {
        val date = CalendarHelper.stringToCalendar(dateString)
        selectedYear = date.get(Calendar.YEAR)
        selectedMonth = date.get(Calendar.MONTH) + 1
        selectedDay = date.get(Calendar.DAY_OF_MONTH)
    }

    private fun hideContent() {
        backgroundImage.setImageResource(R.color.colorPrimary)
        titleBar.text = requireActivity().getString(R.string.loading_message)
        bottomButtonsGroup.visibility = View.GONE
        metadataGroup.visibility = View.GONE
    }

    private fun displayContent(dateString: String) {
        if (dateString.isNotEmpty() && activity != null) {
            val contentData = ContentHelper(requireActivity()).getContentData(dateString)
            titleBar.text = contentData.title
            descriptionBar.text = contentData.desc
            if (PreferenceHelper(requireActivity()).getStringPref(PreferenceHelper.StringPref.last_pulled) == dateString) {
                val lastChecked =
                    DateUtils.getRelativeTimeSpanString(PreferenceHelper(requireActivity()).getLongPref(PreferenceHelper.LongPref.last_checked))
                metadataBar.text = String.format(
                    getString(R.string.metadata_bar_checked),
                    dateString,
                    lastChecked,
                    contentData.copyright
                )
            } else {
                metadataBar.text = String.format(getString(R.string.metadata_bar), dateString, contentData.copyright)
            }
            metadataGroup.visibility = View.VISIBLE
            if (contentData.isImage) {
                bottomButtonsGroup.visibility = View.VISIBLE
                val image = FileSystemHelper(requireActivity()).getImage(contentData.date)
                if (image == null) {
                    Toast.makeText(requireActivity(), getString(R.string.error_image_not_found), Toast.LENGTH_SHORT).show()
                    return
                } else if (image.byteCount > 100 * 1024 * 1024) {
                    Toast.makeText(requireActivity(), getString(R.string.error_image_too_large), Toast.LENGTH_SHORT).show()
                    return
                } else {
                    backgroundImage.setImageBitmap(image)
                }
                fullscreenButton.setOnClickListener(fullscreenButtonListener(contentData.title, dateString))
                shareButton.setOnClickListener(
                    shareButtonListener(
                        dateString,
                        contentData.title,
                        contentData.imageUrl,
                        contentData.imageUrlHd
                    )
                )
                manuallySetButton.setOnClickListener(manuallySetButtonListener(contentData.date, image, contentData.title))
            } else {
                descriptionBar.text = String.format(
                    getString(R.string.apod_not_image),
                    descriptionBar.text,
                    getString(R.string.app_name),
                    contentData.imageUrl
                )
                backgroundImage.setImageResource(R.color.colorPrimary)
                bottomButtonsGroup.visibility = View.GONE
            }
        }
    }

    private fun manuallySetButtonListener(dateString: String, image: Bitmap, title: String) = View.OnClickListener {
        val wallpaperHelper = WallpaperHelper(requireActivity(), PreferenceHelper(requireActivity()))
        val imagePath = FileSystemHelper(requireActivity()).getImagePath(dateString)
        val builder = AlertDialog.Builder(requireActivity())
            .setTitle(getString(R.string.manual_set_title))
            .setMessage(String.format(getString(R.string.manual_set_message), title))
            .setNegativeButton(getString(R.string.manual_set_wallpaper)) { _, _ ->
                wallpaperHelper.updateWallpaper(image)
                Toast.makeText(requireActivity(), String.format(getString(R.string.wallpaper_set), title), Toast.LENGTH_SHORT)
                    .show()
            }
            .setNeutralButton(getString(R.string.manual_set_cancel)) { _, _ -> }
        if (WallpaperHelper.canSetLockScreen()) {
            builder.setPositiveButton(getString(R.string.manual_set_lockscreen)) { _, _ ->
                wallpaperHelper.updateLockScreen(imagePath)
                Toast.makeText(requireActivity(), String.format(getString(R.string.lockscreen_set), title), Toast.LENGTH_SHORT)
                    .show()
            }
        }
        builder.show()
    }

    private fun fullscreenButtonListener(title: String, dateString: String) = View.OnClickListener {
        val imageFile = FileSystemHelper(requireActivity()).getImagePath(dateString)
        val bundle = Bundle().apply {
            putString(ImageFragment.IMAGE_ARG, imageFile.path)
            putString(ImageFragment.TITLE_ARG, title)
        }
        val fragment = ImageFragment().apply { arguments = bundle }
        requireActivity().supportFragmentManager.beginTransaction()
            .setCustomAnimations(
                R.anim.enter_from_right,
                R.anim.exit_to_left,
                R.anim.enter_from_left,
                R.anim.exit_to_right
            )
            .add(R.id.mainFrame, fragment, null)
            .addToBackStack(null)
            .commit()
    }

    private fun shareButtonListener(date: String, title: String, url: String, hdUrl: String) = View.OnClickListener {
        AlertDialog.Builder(requireActivity())
            .setTitle(String.format(getString(R.string.sharing_question), title))
            .setPositiveButton(getString(R.string.sharing_url_hd)) { _, _ -> shareUrl(title, hdUrl) }
            .setNegativeButton(getString(R.string.sharing_url)) { _, _ -> shareUrl(title, url) }
            .setNeutralButton(getString(R.string.sharing_image)) { _, _ ->
                FileSystemHelper(requireActivity()).shareImage(
                    date,
                    title
                )
            }
            .show()
    }

    private fun shareUrl(title: String, url: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, url)
        }
        requireActivity().startActivity(Intent.createChooser(intent, String.format(getString(R.string.sharing_title), title)))
    }
}
