// Package winrt provides minimal, pure-Go Windows Runtime (WinRT) COM bindings
// for displaying, replacing, expiring, and removing Windows toast notifications.
//
// Interface IIDs and vtable layouts match the Windows SDK headers
// (windows.foundation.h, windows.data.xml.dom.h, windows.ui.notifications.h).
// All WinRT calls must be executed on an OS thread initialized via RoInitialize.
package winrt
