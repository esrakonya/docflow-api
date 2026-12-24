// Shows each <time data-local-time> in the reader's own time zone.
// The server writes the time in UTC (for example "24 Dec 2026, 09:00 UTC") and puts the
// exact moment in the datetime attribute. Without JavaScript the UTC text stays.
(function () {
    var format = new Intl.DateTimeFormat('en-GB', {
        day: '2-digit',
        month: 'short',
        year: 'numeric',
        hour: '2-digit',
        minute: '2-digit',
        timeZoneName: 'short'
    });

    document.querySelectorAll('time[data-local-time]').forEach(function (element) {
        var moment = element.getAttribute('datetime');
        if (!moment) {
            return;
        }
        var date = new Date(moment);
        if (isNaN(date.getTime())) {
            return;
        }
        // The UTC text stays visible on hover.
        element.title = element.textContent;
        element.textContent = format.format(date);
    });
})();
